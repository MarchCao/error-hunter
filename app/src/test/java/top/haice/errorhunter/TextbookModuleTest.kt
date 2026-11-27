package top.haice.errorhunter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.haice.errorhunter.ai.TocChapterCandidate
import top.haice.errorhunter.ai.TocMappingSuggestion
import top.haice.errorhunter.ai.TocResponse
import top.haice.errorhunter.ai.TocValidator
import top.haice.errorhunter.ai.Usage
import top.haice.errorhunter.domain.textbook.PageOffset
import top.haice.errorhunter.domain.textbook.TextbookValidation
import java.util.UUID

/** 补充规格 §8：页码偏移换算（正/负/零）、章节校验、TOC Schema 校验（合法/缺字段/页码越界/非法 ID）。 */
class TextbookModuleTest {
    @Test fun `page offset zero positive negative`() {
        assertEquals(5, PageOffset.printedToPdf(5, 0))
        assertEquals(8, PageOffset.printedToPdf(5, 3))
        assertEquals(3, PageOffset.printedToPdf(5, -2))
        assertEquals(5, PageOffset.pdfToPrinted(8, 3))
        assertEquals(5, PageOffset.pdfToPrinted(3, -2))
        assertTrue(PageOffset.isValidPdfPage(1, 10))
        assertFalse(PageOffset.isValidPdfPage(0, 10))
        assertFalse(PageOffset.isValidPdfPage(11, 10))
    }

    @Test fun `chapter validation`() {
        assertEquals(null, TextbookValidation.validateChapter(1, 8, 10))
        assertEquals(null, TextbookValidation.validateChapter(5, null, 10))
        assertTrue(TextbookValidation.validateChapter(0, 8, 10) != null)
        assertTrue(TextbookValidation.validateChapter(11, 12, 10) != null)
        assertTrue(TextbookValidation.validateChapter(8, 5, 10) != null)
        assertTrue(TextbookValidation.validateChapter(1, 11, 10) != null)
    }

    private fun tocResponse(chapters: List<TocChapterCandidate>, suggestions: List<TocMappingSuggestion> = emptyList()) =
        TocResponse(UUID.randomUUID().toString(), 1, "mock", "prompt-toc-v1-mock", Usage(0, 0, 0.0), chapters, suggestions)

    @Test fun `toc valid passes`() {
        val errors = TocValidator.validate(
            tocResponse(listOf(TocChapterCandidate("小数乘法", 1, 1, 8, 0.9f))),
            10, setOf("M_MUL_01"),
        )
        assertTrue(errors.isEmpty())
    }

    @Test fun `toc page out of range rejected`() {
        val errors = TocValidator.validate(
            tocResponse(listOf(TocChapterCandidate("小数乘法", 1, 11, 12, 0.9f))),
            10, setOf("M_MUL_01"),
        )
        assertTrue(errors.isNotEmpty())
    }

    @Test fun `toc illegal level rejected`() {
        val errors = TocValidator.validate(
            tocResponse(listOf(TocChapterCandidate("小数乘法", 3, 1, 8, 0.9f))),
            10, setOf("M_MUL_01"),
        )
        assertTrue(errors.isNotEmpty())
    }

    @Test fun `toc illegal node id rejected`() {
        val errors = TocValidator.validate(
            tocResponse(
                listOf(TocChapterCandidate("小数乘法", 1, 1, 8, 0.9f)),
                listOf(TocMappingSuggestion("小数乘法", "NOT_A_NODE", 0.8f)),
            ),
            10, setOf("M_MUL_01"),
        )
        assertTrue(errors.any { it.contains("NOT_A_NODE") })
    }
}
