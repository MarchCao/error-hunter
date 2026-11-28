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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A01（模拟器）：首次启动、拍照 Intent 返回、权限拒绝及恢复、相册选图、
 * 系统返回、进程重建（Activity 重建 + 落盘重读）。
 *
 * 诚实边界：模拟器相机是虚拟相机/系统相机应用，不是真实相机；
 * “拍照成功返回真实照片”不在模拟器上宣称通过，留给最终真机 5 分钟验收。
 * 本文件只验证：不崩溃、不丢草稿、权限路径提示明确。
 */
@RunWith(AndroidJUnit4::class)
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
        // run 46114832076：pm revoke 会杀掉正在运行的应用进程（上一个测试
        // 的进程还在），随后 runner 报 Process crashed、测试空失败，且
        // A02 的 4 个测试再没跑起来。先 force-stop 再 revoke，revoke
        // 时进程已死，就不会杀死任何东西；launchHome 再起新进程。
        shell("am force-stop ${targetContext().packageName}")
        shell("pm revoke ${targetContext().packageName} ${Manifest.permission.CAMERA}")
        Thread.sleep(500)
        launchHome().use {
            openCapture()
            clickCaptureButton()
            // 系统权限弹窗出现；返回键视为拒绝。弹窗是系统窗口、应用
            // Activity 处于 paused，Espresso.pressBack() 会报
            // NoActivityResumedException，须用 pressBackUnconditionally。
            Thread.sleep(1500)
            Espresso.pressBackUnconditionally()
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
            // 系统相机、应用 Activity 已 paused，pressBack() 报
            // NoActivityResumedException（run 46114832076，68 秒后失败）。
            Thread.sleep(8000)
            Espresso.pressBackUnconditionally()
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
            // 用 pressBackUnconditionally（该用例在 run 46114832076 因
            // 进程崩溃没跑到，改法与 permissionGranted 同理）。
            Thread.sleep(6000)
            Espresso.pressBackUnconditionally()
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
