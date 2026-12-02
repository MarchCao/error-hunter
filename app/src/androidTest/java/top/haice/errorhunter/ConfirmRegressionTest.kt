package top.haice.errorhunter

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import top.haice.errorhunter.ai.ErrorTypes

/**
 * 确认页回归（PR #1 最新指令：本地回归，不等 GitHub 额度重置）。
 *
 * run 46148255433 的 E2E（fca60fd）在确认入库后、Activity 销毁时崩溃：
 * Navigation 2.7.7 抛 IllegalStateException——confirm/{questionId} 的
 * NavBackStackEntry 在 INITIALIZED 状态就被销毁
 * （“State must be at least CREATED to move to DESTROYED”）。
 * 确认本身已成功，数据库断言没执行。
 *
 * 只用合成草稿、不联网、不调千问：走“手动录入（不联网）”进确认页。
 * 判定不用固定 sleep、不用“最新一题”：库里只有这一道题，取到 ID 后
 * 全部断言都按该 ID 查（getByQuestion），并断言复习状态只有一条。
 * 注意：本文件故意不用 9638f00 那 1 秒 sleep——若崩溃复现，
 * 应在关 Activity 时响亮失败，而不是被 sleep 掩盖。
 */
@RunWith(AndroidJUnit4::class)
class ConfirmRegressionTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var childId: String

    @Before
    fun setUp() {
        resetAppState()
        childId = seedChild().id
    }

    @Test
    fun confirmPersistsWhileActivityOpen() {
        container().testCaptureSeedPath = seedCaptureImage()
        ActivityScenario.launch(MainActivity::class.java).use {
            val id = confirmViaManualEntry()
            // Activity 还开着时按题 ID 核对落库：状态、错点卡、复习状态。
            assertConfirmedInDb(id)
            composeRule.waitForIdle()
            // 不 sleep：关 Activity 时若 Navigation 仍崩（run 46148255433
            // 同款），本用例应在此失败，即为复现。
        }
    }

    @Test
    fun confirmSurvivesActivityRecreate() {
        container().testCaptureSeedPath = seedCaptureImage()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val id = confirmViaManualEntry()
            // 确认返回后立刻关闭/重建 Activity，再从错题本打开同一题。
            scenario.recreate()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("错题本").performClick()
            waitForText(STEM)
            composeRule.onNodeWithText(STEM).performScrollTo().performClick()
            // 小g 2026-11-29 决定：先滚动并断言题干，再单独滚动并断言答案，
            // 避免小屏上答案在折叠线以下被误报为缺失。
            composeRule.onNodeWithText(STEM).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("正确答案：9").performScrollTo().assertIsDisplayed()
            assertConfirmedInDb(id)
            composeRule.waitForIdle()
        }
    }

    /**
     * 走手动录入进确认页、填表、点“确认并加入错题库”、回到拍照页，
     * 返回该题的 ID（库里只有这一道题，断言取单条，不按 displayNo 排序）。
     */
    private fun confirmViaManualEntry(): String {
        composeRule.onNodeWithText("拍照录题").performScrollTo().performClick()
        waitForText("拍照 / 导入错题")
        composeRule.onNodeWithText("手动录入（不联网）").performScrollTo().performClick()
        waitForText("确认错题")
        composeRule.onNodeWithText("编辑分析结果").performScrollTo().performClick()
        composeRule.onNodeWithText("题干").performTextInput(STEM)
        composeRule.onNodeWithText("正确答案").performTextInput("9")
        composeRule.onNodeWithText("知识点：未选择").performScrollTo().performClick()
        composeRule.onNodeWithText("除数是小数的小数除法").performScrollTo().performClick()
        composeRule.onNodeWithText("观察到的错误").performTextInput("把除数当成了整数")
        composeRule.onNodeWithText("下次可执行的动作").performTextInput("先把除数化成整数")
        composeRule.onNodeWithText("短提示（≤30 字）").performTextInput("除数化整")
        composeRule.onNodeWithText("错在哪（≤30 字）").performTextInput("除数是小数没化整")
        composeRule.onNodeWithText("为什么错（≤30 字）").performTextInput("忘了小数除法法则")
        composeRule.onNodeWithText("下次怎么做（≤30 字）").performTextInput("先移小数点再算")
        composeRule.onNodeWithText("确认并加入错题库").performScrollTo().performClick()
        waitForText("拍照 / 导入错题")
        val questions = runBlocking {
            container().database.questionDao().observeByChild(childId).first()
        }
        assertEquals("库里应只有这一道合成题", 1, questions.size)
        return questions.first().id
    }

    /** 按题 ID 核对确认落库：状态 CONFIRMED、错点卡内容、复习状态仅一条。 */
    private fun assertConfirmedInDb(id: String) {
        runBlocking {
            val repo = container().repository
            val q = repo.getQuestion(id)
            assertNotNull("题目应存在：$id", q)
            assertEquals("确认后状态应为 CONFIRMED", "CONFIRMED", q!!.status)
            assertEquals("题干应为填入的合成题", STEM, q.stemText)
            assertEquals("正确答案应为 9", "9", q.correctAnswer)
            assertEquals("节点应为 M_DEC_DIV_02", "M_DEC_DIV_02", q.primaryNodeId)
            val summary = container().database.errorSummaryDao().getByQuestion(id)
            assertNotNull("错点卡应已入库", summary)
            assertEquals("错点类型默认 UNKNOWN", ErrorTypes.UNKNOWN, summary!!.errorType)
            assertEquals("观察到的错误应为填入内容", "把除数当成了整数", summary.observedError)
            assertEquals("下次动作应为填入内容", "先把除数化成整数", summary.correctAction)
            assertEquals("短提示应为填入内容", "除数化整", summary.tip)
            assertTrue("错点卡应含“错在哪”", summary.studentSummaryJson.contains("除数是小数没化整"))
            assertTrue("错点卡应含“为什么错”", summary.studentSummaryJson.contains("忘了小数除法法则"))
            assertTrue("错点卡应含“下次怎么做”", summary.studentSummaryJson.contains("先移小数点再算"))
            val state = container().database.reviewStateDao().getByQuestion(id)
            assertNotNull("初始复习状态应存在", state)
            assertEquals("初始复习 stage 应为 0", 0, state!!.stage)
            assertEquals("初始复习应为 DUE", "DUE", state.status)
            assertEquals(
                "复习状态应只有一条",
                1, container().database.reviewStateDao().getAll().size,
            )
        }
    }

    /** 等指定文本出现（onAllNodes 计数；waitUntil 条件里不能用断言类调用）。 */
    private fun waitForText(text: String, timeoutMs: Long = 10_000) {
        try {
            composeRule.waitUntil(timeoutMs) {
                try {
                    composeRule.onAllNodesWithText(text, substring = true)
                        .fetchSemanticsNodes().isNotEmpty()
                } catch (e: Exception) {
                    false
                }
            }
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            val tree = runCatching {
                composeRule.onRoot().printToString()
            }.getOrElse { "<语义树读取失败：${it.message}>" }
            throw AssertionError("等“$text”${timeoutMs}ms 超时，当前界面语义树：\n$tree", e)
        }
    }

    companion object {
        const val STEM = "计算：3.6 ÷ 0.4（回归合成题）"
    }
}
