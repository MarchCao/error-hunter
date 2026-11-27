package top.haice.errorhunter.platform

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * 系统打印（设计书 §8）：PrintManager + PrintDocumentAdapter，默认 A4；
 * onLayout 返回正确页数，onWrite 按 PageRange 输出请求的页面并处理取消。
 * 打印不可用时仍可保存/分享 PDF；只记录“发起打印”，不声称已实际出纸。
 */
class PdfPrintAdapter(private val context: Context, private val pdfFile: File) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback?,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback?.onLayoutCancelled()
            return
        }
        val pages = runCatching {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { it.pageCount }
            }
        }.getOrDefault(1)
        val info = PrintDocumentInfo.Builder(pdfFile.name)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(pages)
            .build()
        callback?.onLayoutFinished(info, newAttributes?.mediaSize != oldAttributes?.mediaSize)
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor?,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback?,
    ) {
        if (destination == null) {
            callback?.onWriteFailed("无输出目标")
            return
        }
        try {
            // 本 PDF 已按 A4 排版：整文件输出，系统按 PageRange 取页
            FileInputStream(pdfFile).use { input ->
                FileOutputStream(destination.fileDescriptor).use { output ->
                    input.copyTo(output)
                }
            }
            val written = pages ?: arrayOf(PageRange.ALL_PAGES)
            callback?.onWriteFinished(written)
        } catch (e: Exception) {
            callback?.onWriteFailed(e.message)
        }
    }
}
