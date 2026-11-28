package top.haice.errorhunter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.Manifest
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import top.haice.errorhunter.ai.Analysis
import top.haice.errorhunter.ai.AnalyzeImage
import top.haice.errorhunter.ai.AnalyzeRequest
import top.haice.errorhunter.ai.CandidateNode
import top.haice.errorhunter.ai.MockAnalyzer
import top.haice.errorhunter.data.local.ChildEntity
import top.haice.errorhunter.data.local.ReviewStateEntity
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.UUID

/** 仪器测试共用种子：操作真实 Room/仓库/文件，不用 Mock 界面替身。 */

fun targetContext(): Context = InstrumentationRegistry.getInstrumentation().targetContext

fun container(): AppContainer =
    (targetContext().applicationContext as ErrorHunterApp).container

/** 每个用例前清库、重建知识树、关闭 Mock 与 PIN、清除代理配置，保证用例独立。 */
fun resetAppState() = runBlocking {
    val c = container()
    c.database.clearAllTables()
    c.repository.seedKnowledgeTree(targetContext())
    c.aiSettings.clear()
    c.aiSettings.setMockEnabled(false)
    c.pinStore.setPinEnabled(false)
}

fun seedChild(nickname: String = "测试孩子"): ChildEntity = runBlocking {
    container().repository.createChild(nickname, 5, "PEP_PROVISIONAL")
}

/** 固定小数除法示例分析（设计书 §4.3）：3.6 ÷ 0.4 = 9，节点 M_DEC_DIV_02。 */
fun mockAnalysis(): Analysis = runBlocking {
    MockAnalyzer().analyze(
        AnalyzeRequest(
            requestId = UUID.randomUUID().toString(),
            knowledgeTreeVersion = "math-g5-v1",
            images = listOf(AnalyzeImage("original", "image/jpeg", "aGVsbG8=")),
            candidateNodes = listOf(CandidateNode("M_DEC_DIV_02", "除数是小数的小数除法")),
        ),
    ).getOrThrow().analysis
}

/** 生成一张带题干文字的 JPEG（合成用例，不用真实作业照片）。 */
fun jpegBytes(text: String = "3.6 ÷ 0.4 = ?"): ByteArray {
    val bmp = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.WHITE)
    val paint = Paint().apply { color = Color.BLACK; textSize = 40f }
    canvas.drawText(text, 20f, 100f, paint)
    return ByteArrayOutputStream().use { out ->
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        out.toByteArray()
    }
}

/** 建草稿并确认，返回 questionId。默认用固定小数除法分析。 */
fun seedConfirmedQuestion(
    childId: String,
    stem: String = "计算：3.6 ÷ 0.4",
    analysis: Analysis = mockAnalysis(),
): String = runBlocking {
    val repo = container().repository
    val draft = repo.createDraft(
        childId, "", "UNKNOWN", null, null,
        emptyList(), emptyList(), "0.9", "3.6 ÷ 4 = 0.9", "manual",
    )
    repo.confirmQuestion(
        draft.id, stem, "NUMERIC", analysis.correctAnswer,
        analysis.solutionSteps, analysis.primaryNodeId, analysis, null,
    )
    draft.id
}

/** 把某题的复习态改为“今天到期”（覆盖确认时默认的次日到期）。 */
fun makeDueToday(questionId: String) = runBlocking {
    val today = LocalDate.now().toString()
    container().database.reviewStateDao().insert(
        ReviewStateEntity(questionId, today, 0, today, "DUE", null, 1),
    )
}

/** 在模拟器上执行 shell 命令（如 pm grant/revoke），阻塞到命令执行完。
 *
 * 旧版只 close() 了返回的 ParcelFileDescriptor——executeShellCommand
 * 是异步的，close 不等命令完成。run 46114832076/46119061844 的
 * permissionDenied 由此崩溃：launchHome 先把应用启动起来，随后
 * force-stop/revoke 才落地、杀掉刚启动的活进程，runner 报
 * Process crashed（logcat 时间线为证：MainActivity 已 RESUMED，
 * force-stop 才执行）。读到 EOF 才是真等完。 */
fun shell(cmd: String) {
    InstrumentationRegistry.getInstrumentation().uiAutomation
        .executeShellCommand(cmd).use { pfd ->
            ParcelFileDescriptor.AutoCloseInputStream(pfd).readBytes()
        }
}

/** 向当前获得焦点的窗口按返回键（系统相机/权限弹窗/相册选择器在前台时用）。
 *
 * 应用 Activity 处于 paused 时，Espresso.pressBack() 与
 * pressBackUnconditionally() 都会抛 NoActivityResumedException
 *（run 46119061844：后者在 A01:103 仍抛此错）；sendKeyDownUpSync
 * 需要 INJECT_EVENTS 权限、测试进程没有（run 46125330942：
 * SecurityException）。UiDevice 经 UiAutomation 注入，不需要该权限。 */
fun pressSystemBack() {
    UiDevice.getInstance(
        InstrumentationRegistry.getInstrumentation(),
    ).pressBack()
}

/** 直接授予 CAMERA（替代 shell pm grant）。
 *
 * run 46130708257：shell pm grant 已执行（logcat 有 Pm main 入口），
 * 但随后请求权限时系统弹窗仍出现——grant 没生效。改用 UiAutomation
 * 的官方授权 API，不走 shell。 */
fun grantCameraPermission() {
    InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
        targetContext().packageName,
        Manifest.permission.CAMERA,
    )
}

/** 点系统权限弹窗的“拒绝”按钮（不要用返回键）。
 *
 * run 46130708257：UiDevice.pressBack() 在弹窗前超时
 *（InteractionController Timed out waiting 1000ms），弹窗没关，
 * 应用 Activity 处于 paused，断言报 No compose hierarchies。
 * 点“拒绝”按钮是确定性操作。resourceId 与语言无关；文本作兜底。 */
fun denyPermissionDialog() {
    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    val deny = device.wait(
        Until.findObject(
            By.res("com.android.packageinstaller:id/permission_deny_button"),
        ),
        5_000,
    ) ?: device.wait(Until.findObject(By.text("DENY")), 2_000)
        ?: device.wait(Until.findObject(By.text("拒绝")), 2_000)
        ?: throw AssertionError("系统权限弹窗未出现或找不到“拒绝”按钮")
    deny.click()
}
