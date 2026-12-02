package top.haice.errorhunter

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 无 PIN 退出验收（小g Review 7271709502，第 3 项）：有 PIN 与无 PIN
 * 退出走同一状态转换——清学生模式、解锁家长、回家长首页并清掉学生页栈，
 * 底部导航恢复显示；错 PIN、取消、返回键都不能绕过。
 *
 * 缺陷实证（修复前）：①无 PIN 退出只导航不置 studentMode=false，底部
 * 导航一直不显示；②学生首页无 BackHandler，系统返回键直接 pop 回
 * 家长首页，全程不验证 PIN。
 */
@RunWith(AndroidJUnit4::class)
class PinExitTest {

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

    private fun waitForNode(text: String, substring: Boolean = true) {
        composeRule.waitUntil(10_000) {
            try {
                composeRule.onNodeWithText(text, substring = substring).assertExists()
                true
            } catch (e: AssertionError) {
                false
            }
        }
    }

    private fun enterStudentMode() {
        // 注意：“进入学生模式”子串命中两个节点（按钮本身 + 下方提示文案
        // “提示：家长进入学生模式无需 PIN……”），substring 匹配必抛
        // 多命中 AssertionError，waitForNode 会当成“没出现”一直等到超时
        // （run 46565604227：5 项全挂在这一行）。按钮文本是精确的，须精确匹配。
        waitForNode("进入学生模式", substring = false)
        composeRule.onNodeWithText("进入学生模式").performScrollTo().performClick()
        waitForNode("退出学生模式")
    }

    /** 在学生模式：退出按钮可见、底部导航隐藏。 */
    private fun assertInStudentMode() {
        composeRule.onNodeWithText("退出学生模式", substring = true).assertIsDisplayed()
        composeRule.onAllNodesWithText("首页")
            .filter(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .assertCountEquals(0)
    }

    /** 在家长首页：底部导航显示、“进入学生模式”可见。 */
    private fun assertOnParentHome() {
        composeRule.onAllNodesWithText("首页")
            .filter(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .assertCountEquals(1)
        // 注意：按钮在折叠线以下（A03 已证：y=660~700，视口高 640），
        // 不滚到可见就 assertIsDisplayed 必失败——节点存在，只是不显示。
        composeRule.onNodeWithText("进入学生模式").performScrollTo().assertIsDisplayed()
    }

    private fun enablePin(pin: String = "1234") {
        assertTrue("应能设置 PIN", container().pinStore.setPin(pin))
        container().pinStore.setPinEnabled(true)
    }

    private fun typePinAndConfirm(pin: String) {
        composeRule.onNodeWithText("家长 PIN").performTextInput(pin)
        composeRule.onNodeWithText("确认").performClick()
    }

    @Test
    fun exitWithoutPinRestoresBottomBar() {
        launchHome()
        enterStudentMode()
        assertInStudentMode()
        composeRule.onNodeWithText("退出学生模式", substring = true).performScrollTo().performClick()
        assertOnParentHome()
    }

    @Test
    fun exitWithPinRequiresCorrectPin() {
        enablePin()
        launchHome()
        enterStudentMode()
        assertInStudentMode()
        composeRule.onNodeWithText("退出学生模式", substring = true).performScrollTo().performClick()
        // 同上：“家长验证”子串还命中弹窗后面的退出按钮
        // （“退出学生模式（家长验证，……”），须精确匹配弹窗标题。
        waitForNode("家长验证", substring = false)
        // 错 PIN：报错、留在学生模式。
        typePinAndConfirm("0000")
        waitForNode("PIN 错误")
        assertInStudentMode()
        // 对 PIN：退出、底部导航恢复。
        composeRule.onNodeWithText("家长 PIN").performTextClearance()
        composeRule.onNodeWithText("家长 PIN").performTextInput("1234")
        composeRule.onNodeWithText("确认").performClick()
        assertOnParentHome()
    }

    @Test
    fun exitWithPinCancelStaysInStudentMode() {
        enablePin()
        launchHome()
        enterStudentMode()
        assertInStudentMode()
        composeRule.onNodeWithText("退出学生模式", substring = true).performScrollTo().performClick()
        waitForNode("家长验证", substring = false)
        composeRule.onNodeWithText("取消").performClick()
        assertInStudentMode()
    }

    @Test
    fun backKeyInStudentModeRequiresPin() {
        enablePin()
        launchHome()
        enterStudentMode()
        assertInStudentMode()
        pressBack()
        // 返回键不直接回家长首页：应弹出家长验证。
        waitForNode("家长验证", substring = false)
        composeRule.onNodeWithText("取消").performClick()
        assertInStudentMode()
    }

    @Test
    fun backKeyWithoutPinExitsStudentMode() {
        launchHome()
        enterStudentMode()
        assertInStudentMode()
        pressBack()
        assertOnParentHome()
    }
}
