package top.haice.errorhunter

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * A04（可自动化部分）：默认浅色配色正文可读性。
 * 按 WCAG 相对亮度公式计算对比度；正文/辅助文字/主色在白色卡片与页面背景上
 * 均须 ≥ 4.5:1。正确色 #16A34A 在白色上约 3.3:1，仅用于大号/粗体标识与图标，
 * 不作小号正文颜色——此处断言其 ≥ 3.0（大号文字阈值）且 < 4.5（不得冒充正文色）。
 * 截图的人工可读性核对见 androidTest 的 A04PdfAndScreenshotTest。
 */
class ThemeContrastTest {

    private fun luminance(argb: Long): Double {
        fun channel(c: Long): Double {
            val v = c / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        val r = channel((argb shr 16) and 0xFF)
        val g = channel((argb shr 8) and 0xFF)
        val b = channel(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun contrast(fg: Long, bg: Long): Double {
        val l1 = luminance(fg)
        val l2 = luminance(bg)
        val (hi, lo) = if (l1 > l2) l1 to l2 else l2 to l1
        return (hi + 0.05) / (lo + 0.05)
    }

    // 与 ui/theme/Theme.kt 的 EhColors 逐值对齐；改动色板时须同步改此处。
    private val primary = 0xFF2563EB
    private val pageBackground = 0xFFF5F7FB
    private val card = 0xFFFFFFFF
    private val textPrimary = 0xFF172033
    // 注意：#64748B 在页面背景上为 4.44:1，未达 4.5:1；主题已改用 #5B6B82。
    private val textSecondary = 0xFF5B6B82
    private val correct = 0xFF16A34A
    private val error = 0xFFDC2626

    @Test fun `body text on card meets 4_5_to_1`() {
        assertTrue(contrast(textPrimary, card) >= 4.5)
        assertTrue(contrast(textSecondary, card) >= 4.5)
    }

    @Test fun `body text on page background meets 4_5_to_1`() {
        assertTrue(contrast(textPrimary, pageBackground) >= 4.5)
        assertTrue(contrast(textSecondary, pageBackground) >= 4.5)
    }

    @Test fun `primary on card and white on primary meet 4_5_to_1`() {
        assertTrue(contrast(primary, card) >= 4.5)
        assertTrue(contrast(0xFFFFFFFF, primary) >= 4.5)
    }

    @Test fun `error on card meets 4_5_to_1`() {
        assertTrue(contrast(error, card) >= 4.5)
    }

    @Test fun `correct color is large text only`() {
        val ratio = contrast(correct, card)
        assertTrue("correct on card should be >= 3.0 (large text), was $ratio", ratio >= 3.0)
        assertTrue("correct on card must stay < 4.5 so it is never used as body text, was $ratio", ratio < 4.5)
    }
}
