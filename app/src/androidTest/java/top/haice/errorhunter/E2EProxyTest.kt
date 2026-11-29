package top.haice.errorhunter

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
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
 * 端到端（Q02）：App → 用户代理 → 千问 → 确认入库。
 *
 * 只在 workflow_dispatch 手动触发的 e2e 任务里跑；代理跑在 CI runner
 * 本机（uvicorn），模拟器经 10.0.2.2 直连。代理地址与令牌由
 * instrumentation 参数传入（proxyUrl / proxyToken）；没传参数时跳过
 * （不算失败），避免普通 PR 误跑真实调用。
 *
 * 同一份测试跑两种模式（小g 7249093648、用户 2026-11-29 定）：
 * - fixture-e2e：代理的 QWEN_BASE_URL 指到 runner 本地 Chat Completions
 *   stub，占位 Key、不读真实 Secret，MOCK_MODE=false，走代理正常解析
 *   与校验；报告明确标为 fixture。
 * - real-e2e：代理连真实千问（DASHSCOPE_API_KEY Secret），全程最多一次
 *   上游尝试（代理 SINGLE_UPSTREAM_ATTEMPT 上限兜底）。
 *
 * 用合成图（3.6 ÷ 0.4，学生答案 0.9），期望正确答案 9、节点 M_DEC_DIV_02、
 * 模型 qwen3-vl-plus、来源 real（非 mock）。
 *
 * 修订（7249093648）：不用固定 sleep、不用“数据库第一题”——操作前后
 * 取题目 ID 差集锁定本次新建的题；断言该题确认状态、分析记录与唯一
 * 初始复习记录；不清数据关闭后重新启动 App，从错题本打开同一题断言
 * 内容。仅测 Activity 重建不能代替冷启动这一段。
 */
@RunWith(AndroidJUnit4::class)
class E2EProxyTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var childId: String

    @Before
    fun setUp() {
        resetAppState()
        childId = seedChild().id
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
        // 操作前拍题目 ID 快照：确认后用差集锁定本次新建的题，不取“第一题”。
        val beforeIds = runBlocking {
            container().database.questionDao().observeByChild(childId).first().map { it.id }.toSet()
        }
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
            // d853bbd 起 pop 由组合副作用发起，上面 waitUntil 等到拍照页
            // 即为条件等待；不再用固定 sleep 等导航落定。
            composeRule.waitForIdle()
        }
        // 落库核对：按 ID 差集锁定本次新建的题，不取“最新一题”。
        val newId = runBlocking {
            val afterIds = container().database.questionDao().observeByChild(childId).first().map { it.id }.toSet()
            val newIds = afterIds - beforeIds
            assertEquals("应恰好新建一道题", 1, newIds.size)
            newIds.first()
        }
        assertConfirmedInDb(newId)
        // 冷启动重开（不清数据）：关掉当前 Activity，重新启动 App，
        // 从错题本打开同一题断言内容；新 Activity 从 Room 重新读库。
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            // 首页同时有“错题本”快捷卡片（Button）与底部导航（Tab），
            // onNodeWithText 会命中两个节点；按 Role 只点底部导航的 Tab。
            composeRule.onAllNodesWithText("错题本")
                .filter(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .onFirst()
                .performClick()
            waitForText(STEM)
            composeRule.onAllNodesWithText(STEM, substring = true)
                .onFirst()
                .performScrollTo()
                .performClick()
            composeRule.onNodeWithText(STEM, substring = true).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("正确答案：9").performScrollTo().assertIsDisplayed()
            assertConfirmedInDb(newId)
            composeRule.waitForIdle()
        }
    }

    /** 按题 ID 核对确认落库：状态、分析记录、唯一初始复习记录。 */
    private fun assertConfirmedInDb(id: String) {
        runBlocking {
            val repo = container().repository
            val q = repo.getQuestion(id)
            assertNotNull("题目应存在：$id", q)
            assertEquals("确认后状态应为 CONFIRMED", "CONFIRMED", q!!.status)
            // 题干只断言含原题子串：fixture 的固定题干是“计算：3.6 ÷ 0.4”，
            // 真实千问如实转录图片上的“3.6 ÷ 0.4 = ?”——两种写法都含
            // STEM，断言 exact 文本会在真实模式误杀（run 46264994919）。
            assertTrue("题干应含原题", q.stemText.contains(STEM))
            assertEquals("正确答案应为 9", "9", q.correctAnswer)
            assertEquals("节点应为 M_DEC_DIV_02", "M_DEC_DIV_02", q.primaryNodeId)
            val row = container().database.analysisResultDao().getByQuestion(id)
            assertNotNull("分析结果应已按 question_id 落库", row)
            assertEquals("应为真实来源", "real", row!!.source)
            assertEquals("模型应为 qwen3-vl-plus", "qwen3-vl-plus", row.model)
            val a = repo.getAnalysisResult(id)
            assertEquals("正确答案应为 9", "9", a?.correctAnswer)
            assertEquals("节点应为 M_DEC_DIV_02", "M_DEC_DIV_02", a?.primaryNodeId)
            assertNotNull("错点卡应已入库", container().database.errorSummaryDao().getByQuestion(id))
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
        /** 合成题原题子串探针：fixture 题干“计算：3.6 ÷ 0.4”与真实千问
         * 转录“3.6 ÷ 0.4 = ?”都含它；断言只用子串，不钉 exact 文本。 */
        const val STEM = "3.6 ÷ 0.4"
    }
}
