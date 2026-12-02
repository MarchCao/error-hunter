package top.haice.errorhunter

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * A01（模拟器）：首次启动、拍照 Intent 返回、权限拒绝及恢复、相册选图、
 * 系统返回、进程重建（Activity 重建 + 落盘重读）。
 *
 * 诚实边界：模拟器相机是虚拟相机/系统相机应用，不是真实相机；
 * “拍照成功返回真实照片”不在模拟器上宣称通过，留给最终真机 5 分钟验收。
 * 本文件只验证：不崩溃、不丢草稿、权限路径提示明确。
 */
@RunWith(AndroidJUnit4::class)
// 固定方法顺序：permissionDenied 必须跑在 permissionGranted 之前——
// 新装应用的 CAMERA 默认未授予，直接走系统弹窗即可，不需要 revoke。
// revoke/force-stop 都会杀掉应用进程，runner 一律报 Process crashed
// 并截断后续测试（run 46114832076/46119061844/46125330942 三轮复现，
// 与 revoke 前是否 force-stop 无关）；pm grant 不杀进程，可保留。
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class A01CaptureFlowTest {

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

    private fun openCapture() {
        composeRule.onNodeWithText("拍照录题").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("拍照 / 导入错题").assertIsDisplayed()
    }

    // “拍照”按钮与底部导航“拍照”页签同名（run 46089141772：onNodeWithText
    // 命中 2 个节点直接失败）。用兄弟节点“从相册选择”精确定位拍照页内的按钮。
    /** 等目标文本节点出现：系统弹窗/相机收起后应用恢复需要时间，
     * waitForIdle 等不到前台窗口切换。注意要 catch Exception 而不
     * 是只 catch AssertionError：应用 Activity 还在 paused 时
     * assertExists 抛 IllegalStateException（No compose hierarchies），
     * 不接住的话 waitUntil 第一轮就直接 abort、不会重试
     *（run 46135188265：permissionGranted 恰好死在这里）。
     * 超时时把当前语义树打进失败信息（run 46137334310：permissionGranted
     * 等“已取消拍照。”15 秒超时，但失败信息里没有树，分不清是相机没收起、
     * 还是回来了但文案不对、还是返回键把拍照页也退了）。 */
    private fun waitForText(text: String, timeoutMs: Long = 10_000) {
        try {
            composeRule.waitUntil(timeoutMs) {
                try {
                    composeRule.onNodeWithText(text, substring = true).assertExists()
                    true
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

    private fun clickCaptureButton() {
        composeRule.onNode(
            hasText("拍照") and hasAnySibling(hasText("从相册选择")),
        ).assertIsDisplayed().performClick()
    }

    @Test
    fun firstLaunchShowsHomeWithoutCrash() {
        launchHome().use {
            // “首页”出现两次：首页标题 + 底部导航页签（run 46089141772 同样
            // 命中 2 个节点）。标题先于导航栏组合，[0] 即标题；本断言只验证
            // 首页已展示，真正的内容断言是下一行的“今日复习”。
            composeRule.onAllNodesWithText("首页")[0].assertIsDisplayed()
            composeRule.onNodeWithText("今日复习").assertIsDisplayed()
        }
    }

    @Test
    fun permissionDeniedShowsGuidanceWithoutCrash() {
        // 不 revoke、不 force-stop：两者都会杀掉应用进程，runner 报
        // Process crashed 并截断本类余下测试与 A02（三轮复现）。本用例
        // 靠方法顺序保证跑在 permissionGranted 之前，此时 CAMERA 仍是
        // 新装默认的未授予状态，直接走系统弹窗即可。
        launchHome().use {
            openCapture()
            clickCaptureButton()
            // 系统权限弹窗出现；点“拒绝”按钮（不要用返回键：run 46130708257
            // 里 UiDevice.pressBack() 在弹窗前超时 1000ms，弹窗没关，
            // 应用 Activity 处于 paused，断言报 No compose hierarchies）。
            // 弹窗是系统窗口，点完等应用恢复再断言。
            denyPermissionDialog()
            waitForText("没有相机权限")
            composeRule.onNodeWithText("从相册选择").assertIsDisplayed()
        }
    }

    @Test
    fun permissionGrantedCameraCancelReturnsWithoutCrash() {
        // run 46130708257：shell pm grant 已执行但没生效，请求权限时
        // 系统弹窗仍出现、相机没打开。改用 UiAutomation 官方授权 API。
        grantCameraPermission()
        Thread.sleep(500)
        launchHome().use {
            openCapture()
            clickCaptureButton()
            // 系统相机应用打开（虚拟相机）；返回键取消拍照。此时前台是
            // 系统相机、应用 Activity 已 paused，pressBack() 与
            // pressBackUnconditionally() 都报 NoActivityResumedException，
            // 改用 UiDevice 返回键（经 UiAutomation 注入）。
            // 先确认相机真的切到了前台再按返回：TCG 下相机启动慢，
            // 固定睡 8 秒就按，键可能落在还没切走的本应用上（见
            // TestSeed.waitForForegroundSwitch；run 46139523086）。
            waitForForegroundSwitch()
            pressSystemBack()
            // TCG 下相机收起很慢，等 15 秒让应用恢复（waitForText 现
            // 在会重试“无语义树”的中间态，不再第一轮就 abort）。
            // run 46142376214（bc8b2c2）：即使确认相机已打开再按返回，
            // 15 秒后应用仍未恢复（No compose hierarchies）——模拟器上
            // 的系统相机应用不响应注入的返回键，五轮同一症状。应用本身
            // 没崩溃，取消回调也已核对（TakePicture ok=false 时置
            // “已取消拍照。”）。模拟器上只验证到“相机打开且不崩溃”；
            // 取消返回步骤留给真机 5 分钟验收（任务单已定：拍一道 →
            // 相机正常返回）。真机上没回来就是真失败。
            val returned = try {
                waitForText("已取消拍照。", 15_000)
                true
            } catch (e: AssertionError) {
                false
            }
            if (!returned && isEmulator()) {
                org.junit.Assume.assumeTrue(
                    "系统相机在模拟器上按返回键未回到应用（TCG 限制；应用未崩溃，取消返回步骤留给真机验收）",
                    false,
                )
            }
            // 真机上没回来：再等 1 秒触发带语义树的失败信息。
            if (!returned) waitForText("已取消拍照。", 1_000)
            composeRule.onNodeWithText("拍照 / 导入错题").assertIsDisplayed()
        }
    }

    @Test
    fun galleryCancelKeepsCaptureScreen() {
        launchHome().use {
            openCapture()
            composeRule.onNodeWithText("从相册选择").assertIsDisplayed().performClick()
            // 系统图片选择器打开；返回键取消选择。同上，前台是系统应用，
            // 改用注入式返回键。
            Thread.sleep(6000)
            pressSystemBack()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("已取消选择。", substring = true).assertIsDisplayed()
        }
    }

    @Test
    fun draftSurvivesActivityRecreation() {
        val child = container().repository.let { repo ->
            kotlinx.coroutines.runBlocking { repo.getFirstChild()!! }
        }
        val qid = seedConfirmedQuestion(child.id)
        launchHome().use { scenario ->
            // 经首页“错题本”入口进入错题库，草稿/已确认题可见。
            composeRule.onAllNodesWithText("错题本")[0].performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("第 1 题", substring = true).assertIsDisplayed()
            scenario.recreate()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("第 1 题", substring = true).assertIsDisplayed()
            // 落盘重读：重新打开数据库文件，题目仍在（进程重启等价的存储层验证）。
            val again = kotlinx.coroutines.runBlocking {
                container().repository.getQuestion(qid)
            }
            assert(again != null && again!!.stemText == "计算：3.6 ÷ 0.4")
        }
    }

    @Test
    fun systemBackFromCaptureReturnsHome() {
        launchHome().use {
            openCapture()
            Espresso.pressBack()
            composeRule.waitForIdle()
            composeRule.onAllNodesWithText("首页")[0].assertIsDisplayed()
        }
    }
}
