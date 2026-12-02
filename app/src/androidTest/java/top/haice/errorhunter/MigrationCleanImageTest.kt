package top.haice.errorhunter

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import top.haice.errorhunter.domain.ReviewEngine
import top.haice.errorhunter.platform.BackupManager
import top.haice.errorhunter.platform.PdfExporter
import top.haice.errorhunter.platform.PdfQuestionSnapshot
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * 迁移验收（用户 PR #1 评论 7251516528，单列）：
 * V0.1 createDraft 把首张原始作答图写入 cleanImagePath（main 分支实证：
 * cleanImagePath = imagePaths.firstOrNull()）；V0.2 的 MIGRATION_1_2 与
 * 备份恢复（restoreSnapshot 直接 insert）均未清理该字段；学生端（复习页、
 * 学生版 PDF）按 cleanImagePath 显示图片，会看到原始作答图。
 *
 * 三项均断言期望行为——迁移与备份恢复两条入口都保留家长端原始证据，
 * 学生端及学生版 PDF 不展示旧作答图；旧字段不能默认信任，只有确认为
 * 干净题图的文件才能进入学生侧。修复落地前三项失败即为缺陷实证，
 * 修复后应全过。
 *
 * 修复 1（小g 裁决 7265618875）已落地：读侧只认 images/clean/（
 * isVerifiedCleanImagePath），迁移 2→3 与恢复时置空来源不明的旧值。
 * 本文件另加两类合成图的第二类：合法净题图仍显示（学生复习页与学生版
 * PDF）。
 * 修复 2（同裁决）已落地：快照自带知识节点，旧格式按 treeVersion 从
 * 内置资产重建，导入前验证全部节点引用，未知节点报错中止且不动目标。
 * 只用合成水印图，不用真实作业照片；不调千问；不碰家庭设备。
 */
@RunWith(AndroidJUnit4::class)
class MigrationCleanImageTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Before
    fun setUp() {
        resetAppState()
        seedChild()
    }

    private fun launchHome(): ActivityScenario<MainActivity> =
        ActivityScenario.launch(MainActivity::class.java).also {
            composeRule.waitForIdle()
        }

    /** 带明显答案水印的合成原图：题干 + 红色“答案：9”水印。 */
    private fun watermarkedAnswerBytes(): ByteArray {
        val bmp = Bitmap.createBitmap(400, 260, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val black = Paint().apply { color = Color.BLACK; textSize = 40f }
        canvas.drawText("3.6 ÷ 0.4 = ?", 20f, 90f, black)
        val red = Paint().apply {
            color = Color.RED; textSize = 64f; typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText("答案：9", 20f, 200f, red)
        return ByteArrayOutputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
            out.toByteArray()
        }
    }

    /**
     * 按 V0.1 状态建一题已确认错题：原始作答图存 images/original/（经
     * FileStore.processBytes，与相册导入同一条处理链），cleanImagePath
     * 指原始图（V0.1 createDraft 的写法），attempt 记录保留原始证据。
     * 返回（题目 ID，原始图相对路径）。
     */
    private fun seedDirtyQuestion(childId: String): Pair<String, String> = runBlocking {
        val repo = container().repository
        val rawPath = container().fileStore
            .processBytes(watermarkedAnswerBytes(), "orig-mig-${UUID.randomUUID()}.jpg").relativePath
        val draft = repo.createDraft(
            childId, "", "UNKNOWN", null, null,
            listOf(rawPath), listOf("hash-mig"), "0.9", "3.6 ÷ 4 = 0.9", "manual",
        )
        repo.confirmQuestion(
            draft.id, "计算：3.6 ÷ 0.4（迁移水印题）", "NUMERIC", "9",
            listOf("被除数和除数同时乘10", "36 ÷ 4 = 9"),
            "M_DEC_DIV_02", mockAnalysis(), rawPath,
        )
        makeDueToday(draft.id)
        draft.id to rawPath
    }

    /**
     * 按 V0.2 正常流程建一题带合法净题图的已确认错题：原始作答图存
     * images/original/，再经 FileStore.saveCleanImage() 另存一份干净题图
     * 到 images/clean/（唯一可信来源），cleanImagePath 指干净图。
     * 返回（题目 ID，干净图相对路径）。
     */
    private fun seedCleanQuestion(childId: String): Pair<String, String> = runBlocking {
        val repo = container().repository
        val rawPath = container().fileStore
            .processBytes(jpegBytes("3.6 ÷ 0.4 = ?"), "orig-clean-${UUID.randomUUID()}.jpg").relativePath
        val cleanPath = container().fileStore
            .saveCleanImage(rawPath, "clean-mig-${UUID.randomUUID()}.jpg").relativePath
        val draft = repo.createDraft(
            childId, "", "UNKNOWN", null, null,
            listOf(rawPath), listOf("hash-clean"), "0.9", "3.6 ÷ 4 = 0.9", "manual",
        )
        repo.confirmQuestion(
            draft.id, "计算：3.6 ÷ 0.4（迁移净题图）", "NUMERIC", "9",
            listOf("被除数和除数同时乘10", "36 ÷ 4 = 9"),
            "M_DEC_DIV_02", mockAnalysis(), cleanPath,
        )
        makeDueToday(draft.id)
        draft.id to cleanPath
    }

    private fun enterStudentMode() {
        composeRule.onNodeWithText("进入学生模式").performScrollTo().performClick()
    }

    private fun waitForNode(text: String) {
        composeRule.waitUntil(10_000) {
            try {
                composeRule.onNodeWithText(text, substring = true).assertExists()
                true
            } catch (e: AssertionError) {
                false
            }
        }
    }

    @Test
    fun studentReviewDoesNotShowMigratedAnswerImage() {
        val child = runBlocking { container().repository.getFirstChild()!! }
        val (qid, rawPath) = seedDirtyQuestion(child.id)
        launchHome().use {
            enterStudentMode()
            composeRule.waitForIdle()
            waitForNode("计算：3.6 ÷ 0.4（迁移水印题）")
            composeRule.onNodeWithText("计算：3.6 ÷ 0.4（迁移水印题）", substring = true)
                .assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            // 期望：学生复习页不展示旧作答图（题图节点不存在）。
            composeRule.onNodeWithContentDescription("题图").assertDoesNotExist()
            // 题干本身仍可见（只禁图，不禁题）。
            composeRule.onNodeWithText("计算：3.6 ÷ 0.4", substring = true).assertIsDisplayed()
        }
        // 家长端原始证据保留：原始文件仍在、attempt 记录仍指向它。
        runBlocking {
            val repo = container().repository
            assertTrue("原始图文件应保留", File(targetContext().filesDir, rawPath).exists())
            val attempts = repo.getAttempts(qid)
            assertTrue(
                "attempt 应保留原始图路径",
                attempts.any { it.originalImagePathsJson.contains(rawPath) },
            )
        }
    }

    @Test
    fun studentReviewShowsVerifiedCleanImage() {
        val child = runBlocking { container().repository.getFirstChild()!! }
        seedCleanQuestion(child.id)
        launchHome().use {
            enterStudentMode()
            composeRule.waitForIdle()
            waitForNode("计算：3.6 ÷ 0.4（迁移净题图）")
            composeRule.onNodeWithText("计算：3.6 ÷ 0.4（迁移净题图）", substring = true)
                .assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            // 合法净题图仍显示（第二类合成图证明）。
            composeRule.onNodeWithContentDescription("题图").assertExists()
            composeRule.onNodeWithText("计算：3.6 ÷ 0.4", substring = true).assertIsDisplayed()
        }
    }

    @Test
    fun studentPdfEmbedsVerifiedCleanImage() = runBlocking {
        val child = container().repository.getFirstChild()!!
        val (qid, cleanPath) = seedCleanQuestion(child.id)
        val q = container().repository.getQuestion(qid)!!
        val snap = PdfQuestionSnapshot(
            displayNo = q.displayNo,
            stemText = q.stemText,
            correctAnswer = q.correctAnswer,
            solutionSteps = listOf("被除数和除数同时乘10", "36 ÷ 4 = 9"),
            errorType = "RULE",
            observedError = "只移动了除数的小数点",
            correctAction = "两个数同时扩大10倍，再计算",
            nodeName = "除数是小数的小数除法",
            cleanImagePath = cleanPath,
        )
        val exporter = PdfExporter(targetContext())
        val student = exporter.export("MIG-QA-02", PdfExporter.Edition.STUDENT, listOf(snap))
        assertTrue("学生版 PDF 应生成", student.exists() && student.length() > 0)
        val bytes = student.readBytes().toString(Charsets.ISO_8859_1)
        val imageCount = "/Subtype /Image".toRegex().findAll(bytes).count()
        assertEquals("学生版 PDF 应嵌入合法净题图", 1, imageCount)
    }

    @Test
    fun studentPdfDoesNotEmbedMigratedAnswerImage() = runBlocking {
        val child = container().repository.getFirstChild()!!
        val (qid, rawPath) = seedDirtyQuestion(child.id)
        val q = container().repository.getQuestion(qid)!!
        val snap = PdfQuestionSnapshot(
            displayNo = q.displayNo,
            stemText = q.stemText,
            correctAnswer = q.correctAnswer,
            solutionSteps = listOf("被除数和除数同时乘10", "36 ÷ 4 = 9"),
            errorType = "RULE",
            observedError = "只移动了除数的小数点",
            correctAction = "两个数同时扩大10倍，再计算",
            nodeName = "除数是小数的小数除法",
            cleanImagePath = rawPath,
        )
        val exporter = PdfExporter(targetContext())
        val student = exporter.export("MIG-QA-01", PdfExporter.Edition.STUDENT, listOf(snap))
        assertTrue("学生版 PDF 应生成", student.exists() && student.length() > 0)
        val bytes = student.readBytes().toString(Charsets.ISO_8859_1)
        val imageCount = "/Subtype /Image".toRegex().findAll(bytes).count()
        assertEquals("学生版 PDF 不应嵌入旧作答图", 0, imageCount)
    }

    /**
     * 备份恢复入口：期望恢复成功，且旧 cleanImagePath 不被信任。
     *
     * run 46268960607 实测：restoreSnapshot 在提交时抛
     * SQLiteConstraintException: FOREIGN KEY constraint failed (787)——
     * restoreSnapshot 先 clearAllTables() 清掉知识树（knowledge_node），
     * 快照又不含知识节点，而已确认题的 primaryNodeId（如 M_DEC_DIV_02）
     * 有外键指向 knowledge_node(id)，重插题目即违反外键。V0.1 同款代码
     * （main 分支实证），即备份恢复对任何已确认题自 V0.1 起就是坏的；
     * 事务内失败会回滚，原库保留（“失败保留原库”成立，但恢复永不成功）。
     * 本测试不断言该外键缺陷的修复方式，只保留期望行为断言：外键修好后，
     * 应继续走到 cleanImagePath 置空的断言。
     */
    @Test
    fun backupRestoreDoesNotTrustDirtyCleanImagePath() {
        runBlocking {
        val child = container().repository.getFirstChild()!!
        val (qid, rawPath) = seedDirtyQuestion(child.id)
        val repo = container().repository
        // 先做一次复习，产生一条历史记录（修复 2 要求覆盖历史复习）。
        assertTrue("应能提交一次复习", repo.submitReview(qid, "APP", ReviewEngine.ReviewResult.SOLO_OK, false, false, "9", null))
        val snap = repo.buildBackupSnapshot()
        // 恢复入口本身（Snapshot 序列化往返 + restoreSnapshot）：不走加密层——
        // 加密层在修复 3 前于 API 24 上已坏（deriveKey 用 PBKDF2WithHmacSHA256，
        // SecretKeyFactory 不存在）。加密层由 backupExportImportRoundTripOnApi24
        // 等三项在 API 24 上实测覆盖。
        val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
        val plain = json.encodeToString(BackupManager.Snapshot.serializer(), snap)
        val restored = json.decodeFromString(BackupManager.Snapshot.serializer(), plain)
        repo.restoreSnapshot(restored, targetContext())
        val q = repo.getQuestion(qid)
        assertNotNull("恢复后题目应存在", q)
        assertEquals("恢复后题目归类应不变", "M_DEC_DIV_02", q!!.primaryNodeId)
        assertNull("恢复后旧 cleanImagePath 不应被信任（期望置空）", q.cleanImagePath)
        // 复习历史保留：reviewState 与 reviewHistory 仍在。
        assertNotNull("恢复后复习状态应保留", repo.getReviewState(qid))
        assertEquals("恢复后复习历史应保留", 1, repo.getReviewHistory(qid).size)
        // 家长端原始证据保留：原始文件仍在、attempt 记录仍指向它。
        assertTrue("原始图文件应保留", File(targetContext().filesDir, rawPath).exists())
        assertTrue(
            "attempt 应保留原始图路径",
            repo.getAttempts(qid).any { it.originalImagePathsJson.contains(rawPath) },
        )
        // 重启后核对：关掉重开，错题本里应看到恢复的题目。
        // 首页同时有“错题本”快捷卡片（Button）与底部导航（Tab），
        // onNodeWithText 会命中两个节点；按 Role 只点底部导航的 Tab。
        launchHome().close()
        launchHome().use {
            composeRule.waitForIdle()
            composeRule.onAllNodesWithText("错题本")
                .filter(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .onFirst()
                .performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("计算：3.6 ÷ 0.4", substring = true).assertIsDisplayed()
        }
    }
    }

    @Test
    fun restoreOldFormatSnapshotReseedsTree() = runBlocking {
        val child = container().repository.getFirstChild()!!
        val (qid, _) = seedDirtyQuestion(child.id)
        // 旧格式备份：快照不含知识节点（解码默认值），只带 treeVersion。
        val oldFormatSnap = container().repository.buildBackupSnapshot()
            .copy(knowledgeNodes = emptyList(), treeVersion = "math-g5-v1")
        resetAppState()
        container().repository.restoreSnapshot(oldFormatSnap, targetContext())
        val q = container().repository.getQuestion(qid)
        assertNotNull("旧格式备份的已确认题应被恢复", q)
        assertEquals("旧格式恢复不得改归类", "M_DEC_DIV_02", q!!.primaryNodeId)
        assertNotNull("知识树应按 treeVersion 从内置资产重建", container().repository.getNode("M_DEC_DIV_02"))
        assertTrue("重建的知识树应含叶节点", container().repository.getLeafNodes("math-g5-v1").isNotEmpty())
    }

    @Test
    fun restoreRejectsUnknownNodeWithoutTouchingTarget() = runBlocking {
        val child = container().repository.getFirstChild()!!
        val (qid, rawPath) = seedDirtyQuestion(child.id)
        val snap = container().repository.buildBackupSnapshot()
        resetAppState()
        seedChild()
        val targetChild = container().repository.getFirstChild()!!
        val (otherId, otherRawPath) = seedDirtyQuestion(targetChild.id)
        val badSnap = snap.copy(
            questions = snap.questions.map { it.copy(primaryNodeId = "M_UNKNOWN_99") },
        )
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { container().repository.restoreSnapshot(badSnap, targetContext()) }
        }
        // 恢复失败必须保留目标实例的原库与原文件。
        val kept = container().repository.getQuestion(otherId)
        assertNotNull("目标实例的原题应保留", kept)
        assertEquals("计算：3.6 ÷ 0.4（迁移水印题）", kept!!.stemText)
        assertTrue("目标实例的原文件应保留", File(targetContext().filesDir, otherRawPath).exists())
        assertNull("未知节点的题目不得被静默丢题后又以别的方式入库", container().repository.getQuestion(qid))
        assertTrue("源题文件未被动过", File(targetContext().filesDir, rawPath).exists())
    }

    @Test
    fun restoreRejectsCorruptSnapshotWithoutTouchingTarget() = runBlocking {
        val child = container().repository.getFirstChild()!!
        val (qid, rawPath) = seedDirtyQuestion(child.id)
        resetAppState()
        seedChild()
        val targetChild = container().repository.getFirstChild()!!
        val (otherId, otherRawPath) = seedDirtyQuestion(targetChild.id)
        // 损坏包（截断的快照 JSON）：入口解码即失败，绝不进入 restoreSnapshot。
        val corruptJson = """{"children": [{"id": "child-1"""
        val json = Json { ignoreUnknownKeys = true }
        assertThrows(SerializationException::class.java) {
            json.decodeFromString(BackupManager.Snapshot.serializer(), corruptJson)
        }
        val kept = container().repository.getQuestion(otherId)
        assertNotNull("损坏包不得改动目标数据", kept)
        assertTrue("目标实例的原文件应保留", File(targetContext().filesDir, otherRawPath).exists())
        assertNull("源题不在目标库里", container().repository.getQuestion(qid))
        assertTrue("源题文件未被动过", File(targetContext().filesDir, rawPath).exists())
        // 注：整包加密损坏（decryptAndVerify）须等修复 3（API 24 的 PBKDF2）
        // 落地后才可在 API 24 上跑通；此处验的是恢复入口的损坏包拒绝。
    }

    @Test
    fun backupExportImportRoundTripOnApi24() = runBlocking {
        val child = container().repository.getFirstChild()!!
        val (qid, rawPath) = seedDirtyQuestion(child.id)
        val repo = container().repository
        assertTrue("应能提交一次复习", repo.submitReview(qid, "APP", ReviewEngine.ReviewResult.SOLO_OK, false, false, "9", null))
        val snap = repo.buildBackupSnapshot()
        // API 24 上 SecretKeyFactory "PBKDF2WithHmacSHA256" 不存在，导出与
        // 解密走的都是 Mac 手算回退（修复 3）；此处即实测该路径。
        val encrypted = container().backupManager.exportFromSnapshot("correct horse", "math-g5-v1", snap)
        resetAppState()
        seedChild()
        val (otherId, _) = seedTargetQuestion()
        val dataJson = container().backupManager.decryptAndVerify("correct horse", encrypted).getOrThrow().dataJson
        val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
        val restored = json.decodeFromString(BackupManager.Snapshot.serializer(), dataJson)
        repo.restoreSnapshot(restored, targetContext())
        val q = repo.getQuestion(qid)
        assertNotNull("API 24 导出/导入后题目应存在", q)
        assertEquals("M_DEC_DIV_02", q!!.primaryNodeId)
        assertEquals("恢复后复习历史应保留", 1, repo.getReviewHistory(qid).size)
        assertTrue("原始图文件应保留", File(targetContext().filesDir, rawPath).exists())
        assertNull("目标实例的原数据应被替换", repo.getQuestion(otherId))
    }

    @Test
    fun backupWrongPasswordDoesNotTouchTarget() = runBlocking {
        val child = container().repository.getFirstChild()!!
        val (qid, rawPath) = seedDirtyQuestion(child.id)
        val encrypted = container().backupManager.exportFromSnapshot(
            "correct horse", "math-g5-v1", container().repository.buildBackupSnapshot(),
        )
        resetAppState()
        seedChild()
        val (otherId, otherRawPath) = seedTargetQuestion()
        assertTrue("错密码应拒绝解密", container().backupManager.decryptAndVerify("wrong password", encrypted).isFailure)
        val kept = container().repository.getQuestion(otherId)
        assertNotNull("错密码不得改动目标数据", kept)
        assertTrue("目标实例的原文件应保留", File(targetContext().filesDir, otherRawPath).exists())
        assertNull("源题不在目标库里", container().repository.getQuestion(qid))
        assertTrue("源题文件未被动过", File(targetContext().filesDir, rawPath).exists())
    }

    @Test
    fun backupCorruptPackageDoesNotTouchTarget() = runBlocking {
        val child = container().repository.getFirstChild()!!
        val (qid, rawPath) = seedDirtyQuestion(child.id)
        val encrypted = container().backupManager.exportFromSnapshot(
            "correct horse", "math-g5-v1", container().repository.buildBackupSnapshot(),
        )
        val tampered = encrypted.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0xFF).toByte() }
        resetAppState()
        seedChild()
        val (otherId, otherRawPath) = seedTargetQuestion()
        assertTrue("损坏包应拒绝解密", container().backupManager.decryptAndVerify("correct horse", tampered).isFailure)
        val kept = container().repository.getQuestion(otherId)
        assertNotNull("损坏包不得改动目标数据", kept)
        assertTrue("目标实例的原文件应保留", File(targetContext().filesDir, otherRawPath).exists())
        assertNull("源题不在目标库里", container().repository.getQuestion(qid))
        assertTrue("源题文件未被动过", File(targetContext().filesDir, rawPath).exists())
    }

    // ---- 恢复入口（小g Review 7271709502，第 1 项）：从设置页实测 ----
    // 系统文件选择器用 Espresso Intents 桩掉：把备份字节写进缓存目录，
    // 经 FileProvider 给出 content:// URI，桩返回该 URI。
    // 每例一次预检即一次 PBKDF2（210,000 轮，TCG 模拟器约 50 秒），
    // 等待上限放 180 秒。

    private fun waitForNodeLong(text: String, timeoutMs: Long = 180_000) {
        composeRule.waitUntil(timeoutMs) {
            try {
                // 注意：等的是状态文本的子串（如“预检失败”、“恢复完成”），
                // 实际节点文本更长，必须 substring=true；精确匹配会一直等到超时。
                composeRule.onNodeWithText(text, substring = true).assertExists()
                true
            } catch (e: AssertionError) {
                false
            }
        }
    }

    private fun writeBackupFile(bytes: ByteArray, name: String): android.net.Uri {
        val file = File(targetContext().cacheDir, name).apply { writeBytes(bytes) }
        return FileProvider.getUriForFile(
            targetContext(), "${targetContext().packageName}.fileprovider", file,
        )
    }

    private fun stubPicker(uri: android.net.Uri) {
        Intents.init()
        Intents.intending(hasAction(Intent.ACTION_OPEN_DOCUMENT))
            .respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(uri)))
    }

    /** 文件选择器桩：返回取消（RESULT_CANCELED，无数据）。 */
    private fun stubPickerCancel() {
        Intents.init()
        Intents.intending(hasAction(Intent.ACTION_OPEN_DOCUMENT))
            .respondWith(ActivityResult(Activity.RESULT_CANCELED, null))
    }

    private fun openSettings(): ActivityScenario<MainActivity> {
        val scenario = launchHome()
        composeRule.onAllNodesWithText("我的")
            .filter(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .onFirst().performClick()
        waitForNode("备份 / 恢复")
        return scenario
    }

    private fun typeRestorePassword(password: String) {
        composeRule.onNodeWithText("备份密码（恢复时输入）").performScrollTo().performTextInput(password)
    }

    private fun tapPickBackup() {
        composeRule.onNodeWithText("选择备份文件并校验").performScrollTo().performClick()
    }

    private fun assertNoConfirmButton() {
        composeRule.onNodeWithText("确认恢复（替换本地数据）").assertDoesNotExist()
    }

    /**
     * 目标原题与附件保留：题行在、源题不在、初始复习记录在、原文件在。
     * 拒绝/取消的同一会话内断言与重启后断言共用。
     */
    private fun assertTargetKept(questionId: String, sourceQid: String, rawPath: String) = runBlocking {
        val repo = container().repository
        assertNotNull("目标原题应在", repo.getQuestion(questionId))
        assertNull("源题不在目标库里", repo.getQuestion(sourceQid))
        assertNotNull("目标原题的初始复习记录应在", repo.getReviewState(questionId))
        assertTrue("目标原文件应保留", File(targetContext().filesDir, rawPath).exists())
    }

    /** 在目标实例种子一题已确认错题（供恢复后核对目标原数据是否保留/被替换）。 */
    private fun seedTargetQuestion(): Pair<String, String> = runBlocking {
        seedDirtyQuestion(container().repository.getFirstChild()!!.id)
    }

    /** 种子一题已确认错题 + 一次复习，导出加密备份，返回（备份字节，源题 ID）。 */
    private fun exportSeededBackup(): Pair<ByteArray, String> = runBlocking {
        val child = container().repository.getFirstChild()!!
        val (qid, _) = seedDirtyQuestion(child.id)
        assertTrue(
            "应能提交一次复习",
            container().repository.submitReview(qid, "APP", ReviewEngine.ReviewResult.SOLO_OK, false, false, "9", null),
        )
        container().backupManager.exportFromSnapshot(
            "correct horse", "math-g5-v1", container().repository.buildBackupSnapshot(),
        ) to qid
    }

    @Test
    fun restoreEntryAcceptsCorrectPackageFromSettings() {
        val (encrypted, sourceQid) = exportSeededBackup()
        resetAppState()
        seedChild()
        val (otherId, _) = seedTargetQuestion()
        val uri = writeBackupFile(encrypted, "restore-ok.ehb")
        try {
            stubPicker(uri)
            openSettings()
            typeRestorePassword("correct horse")
            tapPickBackup()
            waitForNodeLong("确认恢复（替换本地数据）")
            composeRule.onNodeWithText("确认恢复（替换本地数据）").performScrollTo().performClick()
            waitForNodeLong("恢复完成")
            runBlocking {
                val repo = container().repository
                assertNull("目标实例的原数据应被替换", repo.getQuestion(otherId))
                val restored = repo.getQuestion(sourceQid)
                assertNotNull("源题应在恢复后存在", restored)
                assertEquals("恢复后复习历史应保留", 1, repo.getReviewHistory(sourceQid).size)
            }
        } finally {
            Intents.release()
        }
    }

    @Test
    fun restoreEntryRejectsWrongPasswordFromSettings() {
        val (encrypted, sourceQid) = exportSeededBackup()
        resetAppState()
        seedChild()
        val (otherId, otherRawPath) = seedTargetQuestion()
        val uri = writeBackupFile(encrypted, "restore-wrongpw.ehb")
        try {
            stubPicker(uri)
            openSettings()
            typeRestorePassword("wrong password")
            tapPickBackup()
            waitForNodeLong("预检失败")
            assertNoConfirmButton()
            runBlocking {
                val kept = container().repository.getQuestion(otherId)
                assertNotNull("错密码不得改动目标数据", kept)
                assertNull("源题不在目标库里", container().repository.getQuestion(sourceQid))
            }
            assertTrue("目标实例的原文件应保留", File(targetContext().filesDir, otherRawPath).exists())
        } finally {
            Intents.release()
        }
    }

    /**
     * 拒绝后重启保留（小g 7299092282）：错密码拒绝后，不清数据关闭重开，
     * 原题与附件仍在。同一会话内断言不能代替重启核对，单独立项。
     */
    @Test
    fun restoreEntryWrongPasswordPreservesTargetAfterRestart() {
        val (encrypted, sourceQid) = exportSeededBackup()
        resetAppState()
        seedChild()
        val (otherId, otherRawPath) = seedTargetQuestion()
        val uri = writeBackupFile(encrypted, "restore-wrongpw-restart.ehb")
        try {
            stubPicker(uri)
            val scenario = openSettings()
            typeRestorePassword("wrong password")
            tapPickBackup()
            waitForNodeLong("预检失败")
            assertNoConfirmButton()
            assertTargetKept(otherId, sourceQid, otherRawPath)
            // 不清数据关闭重开，再核对一次。
            scenario.close()
            launchHome()
            assertTargetKept(otherId, sourceQid, otherRawPath)
        } finally {
            Intents.release()
        }
    }

    /**
     * 取消后重启保留（小g 7299092282）：确认前取消后，不清数据关闭重开，
     * 原题与附件仍在。
     */
    @Test
    fun restoreEntryCancelPreservesTargetAfterRestart() {
        val (encrypted, sourceQid) = exportSeededBackup()
        resetAppState()
        seedChild()
        val (otherId, otherRawPath) = seedTargetQuestion()
        val uri = writeBackupFile(encrypted, "restore-cancel-restart.ehb")
        try {
            stubPicker(uri)
            val scenario = openSettings()
            typeRestorePassword("correct horse")
            tapPickBackup()
            waitForNodeLong("确认恢复（替换本地数据）")
            composeRule.onNodeWithText("取消").performScrollTo().performClick()
            assertNoConfirmButton()
            composeRule.onNodeWithText("已取消恢复", substring = true).assertIsDisplayed()
            assertTargetKept(otherId, sourceQid, otherRawPath)
            // 不清数据关闭重开，再核对一次。
            scenario.close()
            launchHome()
            assertTargetKept(otherId, sourceQid, otherRawPath)
        } finally {
            Intents.release()
        }
    }

    /**
     * 确认状态第 1 条（小g 7312151298）：重选备份开始时，旧确认入口立即
     * 消失；新预检通过后，新确认才出现。受控等待验证状态切换，不靠 sleep、
     * 不点旧确认。断言顺序是关键：旧确认消失须在点重选后立即断言，
     * 再等新预检的确认按钮出现，否则窗口测不到。
     */
    @Test
    fun restoreEntryRepicksClearOldConfirmImmediately() {
        val (encrypted, sourceQid) = exportSeededBackup()
        resetAppState()
        seedChild()
        val (otherId, otherRawPath) = seedTargetQuestion()
        val uri = writeBackupFile(encrypted, "restore-repick.ehb")
        try {
            stubPicker(uri)
            openSettings()
            typeRestorePassword("correct horse")
            tapPickBackup()
            waitForNodeLong("确认恢复（替换本地数据）")
            // 重选同一备份：旧确认须立即消失。
            tapPickBackup()
            assertNoConfirmButton()
            // 新预检通过后，新确认才出现；旧结果没有重新点亮。
            waitForNodeLong("确认恢复（替换本地数据）")
            assertTargetKept(otherId, sourceQid, otherRawPath)
        } finally {
            Intents.release()
        }
    }

    /**
     * 确认状态第 2 条（小g 7312151298）：文件选择器里取消后，旧确认不得
     * 重新点亮，目标数据原样保留。
     */
    @Test
    fun restoreEntryPickerCancelClearsOldConfirm() {
        val (encrypted, sourceQid) = exportSeededBackup()
        resetAppState()
        seedChild()
        val (otherId, otherRawPath) = seedTargetQuestion()
        val uri = writeBackupFile(encrypted, "restore-pickercancel.ehb")
        try {
            stubPicker(uri)
            openSettings()
            typeRestorePassword("correct horse")
            tapPickBackup()
            waitForNodeLong("确认恢复（替换本地数据）")
            // 换成取消桩再重选：选择器返回取消，旧确认须消失且不再出现。
            Intents.release()
            stubPickerCancel()
            tapPickBackup()
            assertNoConfirmButton()
            composeRule.waitForIdle()
            assertNoConfirmButton()
            assertTargetKept(otherId, sourceQid, otherRawPath)
        } finally {
            Intents.release()
        }
    }

    @Test
    fun restoreEntryRejectsCorruptPackageFromSettings() {
        val (encrypted, sourceQid) = exportSeededBackup()
        val tampered = encrypted.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0xFF).toByte() }
        resetAppState()
        seedChild()
        val (otherId, otherRawPath) = seedTargetQuestion()
        val uri = writeBackupFile(tampered, "restore-corrupt.ehb")
        try {
            stubPicker(uri)
            openSettings()
            typeRestorePassword("correct horse")
            tapPickBackup()
            waitForNodeLong("预检失败")
            assertNoConfirmButton()
            runBlocking {
                assertNotNull("损坏包不得改动目标数据", container().repository.getQuestion(otherId))
                assertNull("源题不在目标库里", container().repository.getQuestion(sourceQid))
            }
            assertTrue("目标实例的原文件应保留", File(targetContext().filesDir, otherRawPath).exists())
        } finally {
            Intents.release()
        }
    }

    @Test
    fun restoreEntryRejectsIncompatibleTreeFromSettings() {
        // 旧格式（节点为空）+ 清单 treeVersion 为本机无内置资产的版本。
        val (encrypted, sourceQid) = runBlocking {
            val child = container().repository.getFirstChild()!!
            val (qid, _) = seedDirtyQuestion(child.id)
            val snap = container().repository.buildBackupSnapshot().copy(knowledgeNodes = emptyList())
            container().backupManager.exportFromSnapshot("correct horse", "math-g5-v99", snap) to qid
        }
        resetAppState()
        seedChild()
        val (otherId, otherRawPath) = seedTargetQuestion()
        val uri = writeBackupFile(encrypted, "restore-badtree.ehb")
        try {
            stubPicker(uri)
            openSettings()
            typeRestorePassword("correct horse")
            tapPickBackup()
            waitForNodeLong("预检失败")
            assertNoConfirmButton()
            runBlocking {
                assertNotNull("不兼容旧树不得改动目标数据", container().repository.getQuestion(otherId))
                assertNull("源题不在目标库里", container().repository.getQuestion(sourceQid))
            }
            assertTrue("目标实例的原文件应保留", File(targetContext().filesDir, otherRawPath).exists())
        } finally {
            Intents.release()
        }
    }

    @Test
    fun restoreEntryRejectsUnknownNodeFromSettings() {
        val (encrypted, sourceQid) = runBlocking {
            val child = container().repository.getFirstChild()!!
            val (qid, _) = seedDirtyQuestion(child.id)
            val snap = container().repository.buildBackupSnapshot()
            val badSnap = snap.copy(
                questions = snap.questions.map { it.copy(primaryNodeId = "M_UNKNOWN_99") },
            )
            container().backupManager.exportFromSnapshot("correct horse", "math-g5-v1", badSnap) to qid
        }
        resetAppState()
        seedChild()
        val (otherId, otherRawPath) = seedTargetQuestion()
        val uri = writeBackupFile(encrypted, "restore-badnode.ehb")
        try {
            stubPicker(uri)
            openSettings()
            typeRestorePassword("correct horse")
            tapPickBackup()
            waitForNodeLong("预检失败")
            assertNoConfirmButton()
            runBlocking {
                assertNotNull("未知节点不得改动目标数据", container().repository.getQuestion(otherId))
                assertNull("源题不在目标库里", container().repository.getQuestion(sourceQid))
            }
            assertTrue("目标实例的原文件应保留", File(targetContext().filesDir, otherRawPath).exists())
        } finally {
            Intents.release()
        }
    }

    @Test
    fun restoreEntryClearsCandidateOnPasswordChange() {
        val (encrypted, _) = exportSeededBackup()
        val uri = writeBackupFile(encrypted, "restore-pwchange.ehb")
        try {
            stubPicker(uri)
            openSettings()
            typeRestorePassword("correct horse")
            tapPickBackup()
            waitForNodeLong("确认恢复（替换本地数据）")
            composeRule.onNodeWithText("备份密码（恢复时输入）").performScrollTo().performTextClearance()
            composeRule.onNodeWithText("备份密码（恢复时输入）").performTextInput("different password")
            assertNoConfirmButton()
        } finally {
            Intents.release()
        }
    }

    @Test
    fun restoreEntryCancelClearsCandidate() {
        val (encrypted, _) = exportSeededBackup()
        val uri = writeBackupFile(encrypted, "restore-cancel.ehb")
        try {
            stubPicker(uri)
            openSettings()
            typeRestorePassword("correct horse")
            tapPickBackup()
            waitForNodeLong("确认恢复（替换本地数据）")
            composeRule.onNodeWithText("取消").performScrollTo().performClick()
            assertNoConfirmButton()
            composeRule.onNodeWithText("已取消恢复", substring = true).assertIsDisplayed()
        } finally {
            Intents.release()
        }
    }

    @Test
    fun restoreEntryClearsCandidateOnFileChange() {
        val (encrypted, sourceQid) = exportSeededBackup()
        val tampered = encrypted.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0xFF).toByte() }
        resetAppState()
        seedChild()
        val (otherId, _) = seedTargetQuestion()
        val goodUri = writeBackupFile(encrypted, "restore-change-good.ehb")
        val badUri = writeBackupFile(tampered, "restore-change-bad.ehb")
        try {
            stubPicker(goodUri)
            openSettings()
            typeRestorePassword("correct horse")
            tapPickBackup()
            waitForNodeLong("确认恢复（替换本地数据）")
            // 换文件：重新桩一个坏包再选一次，旧候选应被清除、预检失败。
            Intents.release()
            stubPicker(badUri)
            tapPickBackup()
            waitForNodeLong("预检失败")
            assertNoConfirmButton()
            runBlocking {
                assertNotNull("换文件失败不得改动目标数据", container().repository.getQuestion(otherId))
                assertNull("源题不在目标库里", container().repository.getQuestion(sourceQid))
            }
        } finally {
            runCatching { Intents.release() }
        }
    }
}
