package top.haice.errorhunter

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
// 注意：assertExists 是 SemanticsNodeInteraction 的成员函数（与
// assertDoesNotExist 同理），import 本身非法；直接调用即可，勿 import。
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A03（模拟器）：两题以上独立录入、按知识树查找、学生今日新题可重做、
 * 正式到期队列与即刻练习分别记账；学生端提交前看不到原作答图、答案、
 * 批注、教材答案线索；几何题无干净图不进学生队列；PIN 开关行为。
 */
@RunWith(AndroidJUnit4::class)
class A03StudentIsolationTest {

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

    @Test
    fun studentCannotSeeAnswerBeforeSubmit() {
        val child = runBlocking { container().repository.getFirstChild()!! }
        val qid = seedConfirmedQuestion(child.id)
        makeDueToday(qid)
        launchHome().use {
            enterStudentMode()
            composeRule.waitForIdle()
            // 学生首页今日队列是 LaunchedEffect 异步加载（加载完成前队列卡片
            // 与退出按钮都不存在），须等节点出现再断言，不能只靠 waitForIdle。
            waitForNode("计算：3.6 ÷ 0.4")
            // 学生首页今日队列中有这道题。
            composeRule.onNodeWithText("计算：3.6 ÷ 0.4", substring = true).assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            // 提交前：题干可见；正确答案、原作答均不可见。
            composeRule.onNodeWithText("计算：3.6 ÷ 0.4", substring = true).assertIsDisplayed()
            composeRule.onNodeWithText("正确答案", substring = true).assertDoesNotExist()
            composeRule.onNodeWithText("0.9").assertDoesNotExist()
            // 点“查看答案”后才可见（查看后本次不能记为独立做对）。
            composeRule.onNodeWithText("查看答案").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("正确答案：9", substring = true).assertIsDisplayed()
        }
    }

    @Test
    fun freshQuestionIsRedoableFromReviewHub() {
        val child = runBlocking { container().repository.getFirstChild()!! }
        seedConfirmedQuestion(child.id) // 当天新错题：已确认、尚未开始复习
        launchHome().use {
            composeRule.onNodeWithText("复习").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("当天新错题订正").assertIsDisplayed()
            composeRule.onNodeWithText("第 1 题", substring = true).assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("计算：3.6 ÷ 0.4", substring = true).assertIsDisplayed()
        }
    }

    @Test
    fun geometryWithoutCleanImageExcludedFromQueue() = runBlocking {
        val repo = container().repository
        val child = repo.getFirstChild()!!
        val normalId = seedConfirmedQuestion(child.id, "计算：3.6 ÷ 0.4")
        val geoAnalysis = mockAnalysis().copy(
            stemText = "如图，求阴影部分面积", needsCleanImage = true,
        )
        val geoDraft = repo.createDraft(child.id, "", "UNKNOWN", null, null,
            emptyList(), emptyList(), null, null, "manual")
        repo.confirmQuestion(geoDraft.id, "如图，求阴影部分面积", "NUMERIC", "12",
            emptyList(), "M_DEC_DIV_02", geoAnalysis, null)
        makeDueToday(normalId)
        makeDueToday(geoDraft.id)
        val queue = repo.todayQueue(child.id)
        assertTrue("普通题应在今日队列", queue.any { it.id == normalId })
        assertFalse("无干净图的几何题不得进学生队列", queue.any { it.id == geoDraft.id })
        assertTrue("无干净图的几何题应标记 needsCleanImage",
            repo.getQuestion(geoDraft.id)?.needsCleanImage == true)
    }

    @Test
    fun twoQuestionsAreIndependentInLibrary() = runBlocking {
        val repo = container().repository
        val child = repo.getFirstChild()!!
        seedConfirmedQuestion(child.id, "计算：3.6 ÷ 0.4")
        seedConfirmedQuestion(child.id, "计算：2.5 × 4",
            mockAnalysis().copy(stemText = "计算：2.5 × 4", correctAnswer = "10", primaryNodeId = "M_MUL_01"))
        val list = repo.observeQuestions(child.id).first()
        assertEquals(2, list.size)
        assertEquals(listOf(1, 2), list.map { it.displayNo }.sorted())
    }

    @Test
    fun pinDisabledExitDoesNotPrompt() {
        launchHome().use {
            enterStudentMode()
            composeRule.waitForIdle()
            waitForNode("退出学生模式")
            composeRule.onNodeWithText("退出学生模式", substring = true).performClick()
            composeRule.waitForIdle()
            // 未开启 PIN：直接回到家长首页，不弹验证框。
            composeRule.onNodeWithText("家长验证").assertDoesNotExist()
            composeRule.onNodeWithText("首页").assertIsDisplayed()
        }
    }

    /** 等目标文本节点出现（最多 10 秒）：学生首页队列是 LaunchedEffect
     * 异步加载，waitForIdle 等不到 Room 查询完成。 */
    /** 进学生模式：家长首页的按钮在折叠线以下（语义树为证：按钮
     * y=660~700，视口高 640），直接 performClick 点不到也不会抛错，
     * 只会原地不动（run 46130708257：三处 waitForNode 超时时界面仍是
     * 家长首页）。先滚到可见再点。 */
    private fun enterStudentMode() {
        composeRule.onNodeWithText("进入学生模式").performScrollTo().performClick()
    }

    private fun waitForNode(text: String) {
        try {
            composeRule.waitUntil(10_000) {
                try {
                    composeRule.onNodeWithText(text, substring = true).assertExists()
                    true
                } catch (e: AssertionError) {
                    false
                }
            }
        } catch (e: ComposeTimeoutException) {
            // 超时仍未出现：把当前语义树打进失败信息，否则下轮还是不知道
            // 停在哪个界面（run 46125330942：三处 waitForNode 都超时，
            // 不知道是没导航、队列为空还是加载中）。
            val tree = runCatching {
                composeRule.onRoot().printToString()
            }.getOrElse { "<语义树读取失败：${it.message}>" }
            throw AssertionError("waitForNode($text) 10 秒超时，当前界面语义树：\n$tree", e)
        }
    }

    @Test
    fun pinEnabledExitRequiresCorrectPin() {
        runBlocking {
            assertTrue(container().pinStore.setPin("1234"))
            container().pinStore.setPinEnabled(true)
        }
        launchHome().use {
            enterStudentMode()
            composeRule.waitForIdle()
            waitForNode("退出学生模式")
            composeRule.onNodeWithText("退出学生模式", substring = true).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("家长验证").assertIsDisplayed()
            // 错 PIN：报错，不返回。
            composeRule.onNodeWithText("家长 PIN").performTextInput("0000")
            composeRule.onNodeWithText("确认").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("PIN 错误", substring = true).assertIsDisplayed()
            composeRule.onNodeWithText("首页").assertDoesNotExist()
            // 对 PIN：先清空错 PIN 再输入正确 PIN（输入框限 6 位，直接追加会被截断）。
            composeRule.onNodeWithText("家长 PIN").performTextClearance()
            composeRule.onNodeWithText("家长 PIN").performTextInput("1234")
            composeRule.onNodeWithText("确认").performClick()
            composeRule.waitForIdle()
            // “首页”出现两次：首页标题 + 底部导航页签（与 A01 firstLaunch
            // 同一歧义），[0] 即标题。
            composeRule.onAllNodesWithText("首页")[0].assertIsDisplayed()
        }
    }
}
