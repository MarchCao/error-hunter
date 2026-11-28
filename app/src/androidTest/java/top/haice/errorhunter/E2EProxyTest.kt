package top.haice.errorhunter

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import top.haice.errorhunter.platform.AnalyzerChoice

/**
 * 端到端（Q02）：App → 用户代理 → 真实千问 → 确认入库。
 *
 * 只在 workflow_dispatch 手动触发的 e2e 任务里跑；代理跑在 CI runner
 * 本机（uvicorn + DASHSCOPE_API_KEY Secret），模拟器经 10.0.2.2 直连。
 * 代理地址与令牌由 instrumentation 参数传入（proxyUrl / proxyToken）；
 * 没传参数时跳过（不算失败），避免普通 PR 误跑真实调用。
 * 用合成图（3.6 ÷ 0.4，学生答案 0.9），期望正确答案 9、节点 M_DEC_DIV_02、
 * 模型 qwen3-vl-plus、来源 real（非 mock）。
 */
@RunWith(AndroidJUnit4::class)
class E2EProxyTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Before
    fun setUp() {
        resetAppState()
        seedChild()
    }

    @Test
    fun realProxyAnalysisConfirmsIntoBank() {
        val args = InstrumentationRegistry.getArguments()
        val proxyUrl = args.getString("proxyUrl")
        val proxyToken = args.getString("proxyToken")
        Assume.assumeTrue(
            "未传入 proxyUrl/proxyToken instrumentation 参数，跳过真实端到端（只在 e2e 任务里跑）",
            !proxyUrl.isNullOrBlank() && !proxyToken.isNullOrBlank(),
        )
        // 配好 App 的 AI：真实代理 + Mock 关。
        val c = container()
        c.aiSettings.save(proxyUrl!!, proxyToken!!)
        c.aiSettings.setMockEnabled(false)
        assertTrue("AI 应已配置", c.aiSettings.isAiConfigured())
        assertEquals("应选真实分析器", AnalyzerChoice.REAL, c.analyzerChoice())
        // 种子图（与 A02 同一条 processBytes 处理链）。
        container().testCaptureSeedPath = seedCaptureImage()
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithText("拍照录题").performScrollTo().performClick()
            waitForAnalyzeButton()
            // 已配置时按钮不带“（未配置 AI）”后缀。
            composeRule.onNodeWithText("发送给千问分析").performScrollTo().performClick()
            // 真实调用：等确认页出现（千问往返 + 模拟器慢，最多等 120 秒）。
            // 注意：waitUntil 的条件里不能用 assertExists/assertIsDisplayed——
            // 它们抛 AssertionError（不是 Exception），catch (e: Exception)
            // 抓不住，第一轮就 abort（run 46146111415：代理其实已跑通一
            // 次真实调用，测试却在第一轮就死了）。用 onAllNodes 计数。
            try {
                composeRule.waitUntil(120_000) {
                    try {
                        composeRule.onAllNodesWithText("确认错题", substring = true)
                            .fetchSemanticsNodes().isNotEmpty()
                    } catch (e: Exception) {
                        false
                    }
                }
            } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
                val tree = runCatching {
                    composeRule.onRoot().printToString()
                }.getOrElse { "<语义树读取失败：${it.message}>" }
                throw AssertionError("等确认页 120 秒超时（真实千问未返回或导航失败），当前界面语义树：\n$tree", e)
            }
            // 确认页内容：正确答案 9、知识点名称；且不是模拟数据。
            composeRule.onNodeWithText("确认错题", substring = true).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("9").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("除数是小数的小数除法", substring = true).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("模拟数据", substring = true).assertDoesNotExist()
            // 点确认入库，回到拍照页。
            composeRule.onNodeWithText("确认并加入错题库").performScrollTo().performClick()
            composeRule.waitUntil(10_000) {
                try {
                    composeRule.onAllNodesWithText("拍照 / 导入错题")
                        .fetchSemanticsNodes().isNotEmpty()
                } catch (e: Exception) {
                    false
                }
            }
            // 回到拍照页后让导航彻底落定再关 Activity：navigate→pop 的
            // NavBackStackEntry 若在 INITIALIZED 状态就被销毁，Navigation
            // 2.7.7 会抛“State must be at least CREATED to move to
            // DESTROYED”（run 46148255433：确认入库本身已成功，崩在
            // Activity 销毁时）。等一帧再关。
            composeRule.waitForIdle()
            Thread.sleep(1000)
        }
        // 落库核对：最新一题的分析结果按 question_id 持久化。
        runBlocking {
            val repo = container().repository
            val child = repo.getFirstChild()!!
            val q = container().database.questionDao().observeByChild(child.id).first().firstOrNull()
            assertNotNull("应有一道新题", q)
            assertEquals("确认后状态应为 CONFIRMED", "CONFIRMED", repo.getQuestion(q!!.id)?.status)
            val row = container().database.analysisResultDao().getByQuestion(q.id)
            assertNotNull("分析结果应已按 question_id 落库", row)
            assertEquals("应为真实来源", "real", row!!.source)
            assertEquals("模型应为 qwen3-vl-plus", "qwen3-vl-plus", row.model)
            val a = repo.getAnalysisResult(q.id)
            assertEquals("正确答案应为 9", "9", a?.correctAnswer)
            assertEquals("节点应为 M_DEC_DIV_02", "M_DEC_DIV_02", a?.primaryNodeId)
        }
    }

    /** 等分析按钮出现（与 A02.waitForAnalyzeButton 同款：onAllNodes 计数，
     * 提示文案也含同一子串时 onNodeWithText 会误报 2 节点）。 */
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
}
