package top.haice.errorhunter

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import top.haice.errorhunter.platform.PdfExporter
import top.haice.errorhunter.platform.PdfQuestionSnapshot
import java.io.File
import java.io.FileOutputStream

/**
 * A04（模拟器）：学生版/家长版 PDF 各导出一份（中文、含图题、分页、题号、
 * 可打开）；按题号登记纸面结果不重复推进（见 A02 重复提交幂等）；
 * 至少一组截图验证默认配色正文可读（截图存入外部文件，由 CI 拉取为附件，
 * 可读性由审核人看截图判定；对比度数值见 JVM 单测 ThemeContrastTest）。
 *
 * 未覆盖（NOT RUN，见 QA 报告）：进入系统打印预览（需系统打印 UI，
 * 留给最终真机验收）；实体打印（任务单明确不要求）。
 */
@RunWith(AndroidJUnit4::class)
class A04PdfAndScreenshotTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Before
    fun setUp() {
        resetAppState()
        seedChild()
    }

    private fun snapshot(displayNo: Int, withImage: Boolean): PdfQuestionSnapshot {
        var cleanPath: String? = null
        if (withImage) {
            val dir = File(targetContext().filesDir, "images/clean").also { it.mkdirs() }
            File(dir, "test-$displayNo.jpg").writeBytes(jpegBytes("第 $displayNo 题图：3.6 ÷ 0.4"))
            cleanPath = "images/clean/test-$displayNo.jpg"
        }
        return PdfQuestionSnapshot(
            displayNo = displayNo,
            stemText = "计算：第 $displayNo 题，3.6 ÷ 0.4 的商是多少？请写出计算过程并验算结果是否正确。",
            correctAnswer = "9",
            solutionSteps = listOf("被除数和除数同时乘10", "36 ÷ 4 = 9"),
            errorType = "RULE",
            observedError = "只移动了除数的小数点",
            correctAction = "两个数同时扩大10倍，再计算",
            nodeName = "除数是小数的小数除法",
            cleanImagePath = cleanPath,
        )
    }

    private fun pageCountOf(file: File): Int {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer -> return renderer.pageCount }
        }
    }

    @Test
    fun studentAndParentPdfExportAndOpen() = runBlocking {
        val exporter = PdfExporter(targetContext())
        val questions = (1..10).map { snapshot(it, withImage = it == 1) }
        val student = exporter.export("BATCH-QA-01", PdfExporter.Edition.STUDENT, questions)
        val parent = exporter.export("BATCH-QA-01", PdfExporter.Edition.PARENT, questions)
        assertTrue("学生版 PDF 应生成", student.exists() && student.length() > 0)
        assertTrue("家长版 PDF 应生成", parent.exists() && parent.length() > 0)
        assertTrue("学生版应可打开且至少 1 页", pageCountOf(student) >= 1)
        assertTrue("家长版应可打开且至少 1 页", pageCountOf(parent) >= 1)
        // 10 道含图长题干：家长版（含答案/步骤/错点）应分页。
        assertTrue("家长版 10 道题应分页（>=2 页），实际 ${pageCountOf(parent)} 页", pageCountOf(parent) >= 2)
        // 学生版与家长版题号对应：同一批次同一题集，页数接近（学生版内容更少，页数 <= 家长版）。
        assertTrue("学生版页数不应超过家长版", pageCountOf(student) <= pageCountOf(parent))
    }

    @Test
    fun screenshotsSavedForContrastReview() {
        val child = runBlocking { container().repository.getFirstChild()!! }
        seedConfirmedQuestion(child.id)
        val dir = File(targetContext().getExternalFilesDir("qa-screenshots")!!, "v0.2").also { it.mkdirs() }
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            saveShot(dir, "01-home.png")
            composeRule.onAllNodesWithText("错题本")[0].performClick()
            composeRule.waitForIdle()
            saveShot(dir, "02-library.png")
            composeRule.onNodeWithText("第 1 题", substring = true).performClick()
            composeRule.waitForIdle()
            saveShot(dir, "03-detail.png")
        }
        assertTrue(File(dir, "01-home.png").exists())
        assertTrue(File(dir, "02-library.png").exists())
        assertTrue(File(dir, "03-detail.png").exists())
    }

    private fun saveShot(dir: File, name: String) {
        // API 24：Compose captureToImage 依赖的 PixelCopy.request 重载
        // 不存在（run 46119061844：NoSuchMethodError），改用
        // UiAutomation 全屏截图（API 18+ 可用）。API 26+ 仍用
        // captureToImage（只截应用窗口）。
        val bmp: Bitmap = if (android.os.Build.VERSION.SDK_INT >= 26) {
            composeRule.onRoot().captureToImage().asAndroidBitmap()
        } else {
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .uiAutomation.takeScreenshot()
                ?: error("takeScreenshot returned null")
        }
        FileOutputStream(File(dir, name)).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}
