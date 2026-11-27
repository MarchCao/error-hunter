package top.haice.errorhunter.domain.textbook

/** 补充规格 §2/§7：PDF 页码 = 印刷页码 + offset；偏移可为负，逐本设置。 */
object PageOffset {
    /** 印刷页码 → PDF 页码（1-based）。 */
    fun printedToPdf(printedPage: Int, offset: Int): Int = printedPage + offset
    /** PDF 页码（1-based）→ 印刷页码。 */
    fun pdfToPrinted(pdfPage: Int, offset: Int): Int = pdfPage - offset
    fun isValidPdfPage(pdfPage: Int, pageCount: Int): Boolean = pdfPage in 1..pageCount
}

/** 错题详情“教材跳转”入口数据（补充规格 §7）。 */
data class TextbookJump(
    val textbookId: String,
    val textbookTitle: String,
    val chapterTitle: String?,
    val startPdfPage: Int,
    val startPrintedPage: Int,
)

object TextbookValidation {
    /** 章节页码合法性：起页 ≥1、止页 ≥ 起页（若填）、均 ≤ 总页数。 */
    fun validateChapter(startPdfPage: Int, endPdfPage: Int?, pageCount: Int): String? {
        if (startPdfPage < 1 || startPdfPage > pageCount) return "起始页超出范围（1–$pageCount）"
        if (endPdfPage != null && (endPdfPage < startPdfPage || endPdfPage > pageCount)) return "结束页超出范围"
        return null
    }
}
