package top.haice.errorhunter

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import top.haice.errorhunter.domain.ReviewEngine

/**
 * A02（模拟器）：未配置/断网/错误令牌/超时/结构非法/预算不足均明确提示或保留
 * 可恢复草稿；可继续手动录题；家庭包绝不生成固定示例；并发两题、返回顺序
 * 反转、进程重建不串题；重复提交不重复入库/扣费。
 *
 * 其中网络分级提示（401/429/超时/断网/422）已由 JVM 单测 AiGateTest 覆盖
 * （mapAnalyzeError）；代理侧 401/429/422/502/504 由 proxy Q01 契约测试覆盖。
 * 本文件覆盖：未配置时手动录入可用、两题分析结果不串、重复提交幂等。
 */
@RunWith(AndroidJUnit4::class)
class A02ErrorHandlingTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Before
    fun setUp() {
        resetAppState()
        seedChild()
    }

    @Test
    fun unconfiguredShowsManualEntryAndDisablesAi() {
        // 先把合成图经 FileStore 存好、写进测试种子：拍照页的分析按钮
        // 只在有图之后才渲染（run 46135188265 语义树定案：无图时树里
        // 只有“拍照/从相册选择”，没有分析按钮与手动录入按钮），而
        // 模拟器上的系统相机/相册都不可靠，种子走同一条 processBytes
        // 处理链、只绕过选择器 UI。AI 仍是未配置状态。
        container().testCaptureSeedPath = seedCaptureImage()
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            // “拍照录题”也在可滚内容里，先滚到可见再点（家长首页内容
            // 超出小屏高度时它可能在折叠线以下，直接点会原地不动）。
            composeRule.onNodeWithText("拍照录题").performScrollTo().performClick()
            // 等分析按钮出现（种子图加载需要时间）。
            waitForAnalyzeButton()
            // 未配置 AI：分析按钮置灰并标明未配置，手动录入可用。
            composeRule.onNodeWithText("发送给千问分析（未配置 AI）").performScrollTo().assertIsDisplayed().assertIsNotEnabled()
            composeRule.onNodeWithText("手动录入（不联网）").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("未配置 AI 服务", substring = true).performScrollTo().assertIsDisplayed()
        }
    }

    /** 等分析按钮出现（两种文案都算：未配置时带“（未配置 AI）”后缀，
     * 已配置时不带）。超时则把当前语义树打进失败信息。
     * run 46137334310 定案：不能用 onNodeWithText + substring 等——
     * 提示文案“未点击‘发送给千问分析’前，图片不会上传。”也含同一子串，
     * 命中 2 个节点会一直抛 AssertionError、等满 10 秒超时（按钮其实
     * 一直在树里）。改用 onAllNodes 计数，有 1 个就算。 */
    private fun waitForAnalyzeButton() {
        try {
            composeRule.waitUntil(10_000) {
                try {
                    composeRule.onAllNodesWithText("发送给千问分析", substring = true)
                        .fetchSemanticsNodes().isNotEmpty()
                } catch (e: Exception) {
                    false
                }
            }
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            val tree = runCatching {
                composeRule.onRoot().printToString()
            }.getOrElse { "<语义树读取失败：${it.message}>" }
            throw AssertionError("等“发送给千问分析”按钮 10 秒超时，当前界面语义树：\n$tree", e)
        }
    }

    @Test
    fun twoQuestionsKeepSeparateAnalysisEvenWhenReadBackReversed() = runBlocking {
        val repo = container().repository
        val child = repo.getFirstChild()!!
        val q1 = repo.createDraft(child.id, "计算：3.6 ÷ 0.4", "NUMERIC", "9", "M_DEC_DIV_02",
            emptyList(), emptyList(), "0.9", "3.6 ÷ 4 = 0.9", "manual")
        val q2 = repo.createDraft(child.id, "计算：2.5 × 4", "NUMERIC", "10", "M_MUL_01",
            emptyList(), emptyList(), "8", "2.5 × 3 = 7.5", "manual")
        val a1 = mockAnalysis()
        val a2 = mockAnalysis().copy(stemText = "计算：2.5 × 4", correctAnswer = "10", primaryNodeId = "M_MUL_01")
        // 故意反序写入：先写第 2 题，再写第 1 题。
        repo.saveAnalysisResult(q2.id, a2, "manual", "manual", "req-2")
        repo.saveAnalysisResult(q1.id, a1, "manual", "manual", "req-1")
        // 再反序读回：各自仍对应自己的题。
        assertEquals("计算：2.5 × 4", repo.getAnalysisResult(q2.id)?.stemText)
        assertEquals("计算：3.6 ÷ 0.4", repo.getAnalysisResult(q1.id)?.stemText)
        assertEquals("10", repo.getAnalysisResult(q2.id)?.correctAnswer)
        assertEquals("9", repo.getAnalysisResult(q1.id)?.correctAnswer)
        assertEquals("manual", repo.getAnalysisSource(q1.id))
    }

    @Test
    fun duplicateSubmitWithSameEventIdDoesNotDoubleAdvance() = runBlocking {
        val repo = container().repository
        val child = repo.getFirstChild()!!
        val qid = seedConfirmedQuestion(child.id)
        makeDueToday(qid)
        val first = repo.submitReview(qid, "APP", ReviewEngine.ReviewResult.SOLO_OK, false, false, null, null, "evt-dup-1")
        val second = repo.submitReview(qid, "APP", ReviewEngine.ReviewResult.SOLO_OK, false, false, null, null, "evt-dup-1")
        assertTrue("首次提交应生效", first)
        assertFalse("同一 eventId 重复提交不得再次生效", second)
        val history = repo.getReviewHistory(qid)
        assertEquals("重复提交不得重复记历史", 1, history.size)
        assertEquals("重复提交不得重复推进阶段", 1, repo.getReviewState(qid)?.stage)
    }

    @Test
    fun failedAnalysisKeepsDraftRecoverable() = runBlocking {
        // 模拟“分析失败回 DRAFT”：草稿仍在库中，可改用手动录入（状态机保证）。
        val repo = container().repository
        val child = repo.getFirstChild()!!
        val draft = repo.createDraft(child.id, "", "UNKNOWN", null, null,
            emptyList(), emptyList(), null, null, "manual")
        repo.setQuestionStatus(draft.id, "ANALYZING")
        repo.setQuestionStatus(draft.id, "DRAFT") // 失败/取消回 DRAFT
        val back = repo.getQuestion(draft.id)
        assertEquals("DRAFT", back?.status)
        assertTrue("草稿可重新打开确认", back != null)
    }
}
