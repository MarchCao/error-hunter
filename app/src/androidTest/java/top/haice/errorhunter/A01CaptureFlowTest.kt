package top.haice.errorhunter

import android.Manifest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
            // 系统权限弹窗出现；返回键视为拒绝。弹窗是系统窗口、应用
            // Activity 处于 paused，Espresso.pressBack() 会报
            // NoActivityResumedException，pressBackUnconditionally() 同样会抛（run 46119061844，A01:103），改用注入式返回键。
            Thread.sleep(1500)
            pressSystemBack()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("没有相机权限", substring = true).assertIsDisplayed()
            composeRule.onNodeWithText("从相册选择").assertIsDisplayed()
        }
    }

    @Test
    fun permissionGrantedCameraCancelReturnsWithoutCrash() {
        shell("pm grant ${targetContext().packageName} ${Manifest.permission.CAMERA}")
        Thread.sleep(500)
        launchHome().use {
            openCapture()
            clickCaptureButton()
            // 系统相机应用打开（虚拟相机）；返回键取消拍照。此时前台是
            // 系统相机应用打开（虚拟相机）；返回键取消拍照。此时前台是
            // 系统相机、应用 Activity 已 paused，pressBack() 与
            // pressBackUnconditionally() 都报 NoActivityResumedException，
            // 改用注入式返回键。
            Thread.sleep(8000)
            pressSystemBack()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("已取消拍照。", substring = true).assertIsDisplayed()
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
