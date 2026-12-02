package top.haice.errorhunter.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

@Serializable
data class PdfQuestionSnapshot(
    val displayNo: Int,
    val stemText: String,
    val correctAnswer: String?,
    val solutionSteps: List<String>,
    val errorType: String,
    val observedError: String?,
    val correctAction: String?,
    val nodeName: String,
    val cleanImagePath: String?,
    /** 教材章节及印刷页码（补充规格 §7，M3）：有映射才显示。 */
    val textbookRef: String? = null,
)

/**
 * PDF 导出（设计书 §8）：PdfDocument + Canvas/StaticLayout，A4（595×842pt），边距 36pt，正文 12pt。
 * 学生版绝不含正确答案、原错答案、解析、完整错点卡或原始错误图片。
 * 家长版与同一批次题号完全对应，含答案/步骤/错点与结果勾选区。
 */
class PdfExporter(private val context: Context) {
    private val pdfDir: File get() = File(context.filesDir, "pdf").also { it.mkdirs() }

    enum class Edition { STUDENT, PARENT }

    data class Page(val snapshot: PdfQuestionSnapshot)

    suspend fun export(
        batchNo: String,
        edition: Edition,
        questions: List<PdfQuestionSnapshot>,
        hideNodeNames: Boolean = false,
        showTextbookRefInStudent: Boolean = false,
    ): File = withContext(Dispatchers.IO) {
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36
        val textPaint = TextPaint().apply {
            color = 0xFF000000.toInt()
            textSize = 12f
            typeface = Typeface.DEFAULT
        }
        val titlePaint = TextPaint().apply {
            color = 0xFF000000.toInt()
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
        }
        val smallPaint = TextPaint().apply {
            color = 0xFF333333.toInt()
            textSize = 10f
        }
        val linePaint = Paint().apply { color = 0xFF999999.toInt(); strokeWidth = 1f }

        var pageNumber = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas: Canvas = page.canvas
        var y = margin

        fun newPage() {
            doc.finishPage(page)
            pageNumber++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            canvas = page.canvas
            y = margin
        }

        fun drawText(text: String, paint: TextPaint, indent: Int = margin): Int {
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, pageWidth - indent - margin)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build()
            if (y + layout.height > pageHeight - margin) newPage()
            canvas.save()
            canvas.translate(indent.toFloat(), y.toFloat())
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + 6
            return layout.height
        }

        fun drawFooter() {
            canvas.drawText("错题猎人 · 批次 $batchNo · 第 $pageNumber 页", margin.toFloat(), (pageHeight - 18).toFloat(), smallPaint)
        }

        drawText(if (edition == Edition.STUDENT) "错题练习卷" else "错题练习卷（家长版）", titlePaint)
        drawText("批次：$batchNo　共 ${questions.size} 题", smallPaint)
        y += 6

        var currentGroup: String? = null
        for (q in questions) {
            val group = if (hideNodeNames) "练习题" else q.nodeName
            if (group != currentGroup) {
                currentGroup = group
                if (y > pageHeight - 120) newPage()
                drawText("【$group】", TextPaint().apply {
                    color = 0xFF000000.toInt(); textSize = 13f; typeface = Typeface.DEFAULT_BOLD
                })
            }
            // 每题至少预留作答区：短题 60pt、长题 120pt
            val minSpace = if (q.stemText.length > 80) 120 else 60
            if (y + minSpace > pageHeight - margin) newPage()
            drawText("第 ${q.displayNo} 题　${q.stemText}", textPaint)
            // 干净题图（学生版与家长版均可使用干净题图；原始错误图永不输出）。
            // 只读来源已确认的净题图（小g 裁决 7265618875）：历史字段有值
            // 不等于可信，来源不明的旧值不展示。
            q.cleanImagePath?.takeIf { isVerifiedCleanImagePath(it) }?.let { rel ->
                val file = File(context.filesDir, rel)
                if (file.exists()) {
                    val bmp = BitmapFactory.decodeFile(file.absolutePath)
                    bmp?.let {
                        val maxW = pageWidth - margin * 2
                        val scale = minOf(1f, maxW.toFloat() / it.width)
                        val w = (it.width * scale).toInt()
                        val h = (it.height * scale).toInt()
                        if (y + h > pageHeight - margin) newPage()
                        val scaled = Bitmap.createScaledBitmap(it, w, h, true)
                        canvas.drawBitmap(scaled, margin.toFloat(), y.toFloat(), null)
                        if (scaled != it) scaled.recycle()
                        it.recycle()
                        y += h + 8
                    }
                }
            }
            // 教材章节及印刷页码（补充规格 §7）：家长版有映射即显示；学生版默认不显示，家长导出时可 opt-in
            if (q.textbookRef != null && (edition == Edition.PARENT || showTextbookRefInStudent)) {
                drawText("教材：${q.textbookRef}", textPaint)
            }
            if (edition == Edition.PARENT) {
                q.correctAnswer?.let { drawText("正确答案：$it", textPaint) }
                q.solutionSteps.forEachIndexed { i, s -> drawText("步骤${i + 1}：$s", textPaint) }
                q.observedError?.let { drawText("错点：$it", textPaint) }
                q.correctAction?.let { drawText("下次注意：$it", textPaint) }
                drawText("结果：□ 独立做对　□ 提示后做对　□ 做错　□ 不会　□ 未做", textPaint)
            }
            // 作答区
            val answerHeight = minSpace
            if (y + answerHeight > pageHeight - margin) newPage()
            canvas.drawLine(margin.toFloat(), y.toFloat(), (pageWidth - margin).toFloat(), y.toFloat(), linePaint)
            y += answerHeight
            canvas.drawLine(margin.toFloat(), y.toFloat(), (pageWidth - margin).toFloat(), y.toFloat(), linePaint)
            y += 14
            drawFooter()
        }
        drawFooter()
        doc.finishPage(page)

        val fileName = "error-hunter-$batchNo-${if (edition == Edition.STUDENT) "student" else "parent"}.pdf"
        val outFile = File(pdfDir, fileName)
        val tmp = File(pdfDir, "$fileName.tmp")
        FileOutputStream(tmp).use { doc.writeTo(it) }
        doc.close()
        tmp.renameTo(outFile) // 原子替换
        outFile
    }
}
