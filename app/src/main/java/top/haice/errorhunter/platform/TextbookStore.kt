package top.haice.errorhunter.platform

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.haice.errorhunter.domain.Hashing
import java.io.File

/**
 * 教材文件存储（补充规格 §2，ADR-TB-02）：
 * SAF 导入后复制到 APP 私有目录（filesDir/textbooks/<textbook_id>/），只保存相对路径；
 * 不持久持有外部 URI。复制前算整个文件 SHA-256 判重；导入时用 PdfRenderer 校验可打开且页数 > 0；
 * 失败不留孤儿文件。
 */
class TextbookStore(private val context: Context) {
    data class Imported(val fileSha256: String, val relativePath: String, val pageCount: Int)

    suspend fun importPdf(uri: Uri, textbookId: String, fileName: String): Imported =
        withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "textbooks/$textbookId").also { it.mkdirs() }
            val dest = File(dir, fileName)
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalArgumentException("无法读取所选文件")
                val sha = Hashing.sha256Hex(bytes)
                dest.writeBytes(bytes)
                val pageCount = openPageCount(dest)
                require(pageCount > 0) { "PDF 页数为 0" }
                Imported(sha, "textbooks/$textbookId/$fileName", pageCount)
            } catch (e: Exception) {
                runCatching { dest.delete() }
                runCatching { if (dir.list()?.isEmpty() == true) dir.delete() }
                throw e
            }
        }

    /** 用 PdfRenderer 打开校验并返回页数；打不开即抛错。 */
    fun openPageCount(file: File): Int {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer -> return renderer.pageCount }
        }
    }

    fun resolve(relativePath: String): File = File(context.filesDir, relativePath)

    fun deleteTextbookFiles(textbookId: String) {
        runCatching { File(context.filesDir, "textbooks/$textbookId").deleteRecursively() }
    }
}
