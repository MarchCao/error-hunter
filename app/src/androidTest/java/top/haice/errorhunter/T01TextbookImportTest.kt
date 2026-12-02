package top.haice.errorhunter

import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import top.haice.errorhunter.data.local.TextbookEntity
import top.haice.errorhunter.domain.Hashing
import java.io.File
import java.util.UUID

/**
 * T01（模拟器，无真实教材即可跑）：自制正常 PDF、损坏样本的导入、
 * 离线翻页（页数校验）、判重、删除后重新导入、缺失文件提示。
 * 印刷页码换算（非连续页码、版本切换）见 JVM 单测 TextbookModuleTest。
 * 加密 PDF 样本：测试环境无 PDF 加密写出工具，记 NOT RUN（见 QA 报告）。
 */
@RunWith(AndroidJUnit4::class)
class T01TextbookImportTest {

    @Before
    fun setUp() {
        resetAppState()
        seedChild()
    }

    /** 自制 3 页 PDF（每页一行文字，模拟正常教材页）。 */
    private fun makePdf(pages: Int, file: File): ByteArray {
        val doc = PdfDocument()
        repeat(pages) { i ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
            val paint = Paint().apply { textSize = 24f }
            page.canvas.drawText("自制教材第 ${i + 1} 页：小数除法", 40f, 100f, paint)
            doc.finishPage(page)
        }
        val out = java.io.ByteArrayOutputStream()
        doc.writeTo(out)
        doc.close()
        val bytes = out.toByteArray()
        file.writeBytes(bytes)
        return bytes
    }

    @Test
    fun importNormalPdfDedup() = runBlocking {
        val repo = container().repository
        val store = container().textbookStore
        val child = repo.getFirstChild()!!
        val src = File(targetContext().cacheDir, "tb-normal.pdf")
        val bytes = makePdf(3, src)
        val sha = Hashing.sha256Hex(bytes)

        val imported = store.importPdf(Uri.fromFile(src), "tb-test-1", "textbook.pdf")
        assertEquals(3, imported.pageCount)
        assertEquals(sha, imported.fileSha256)

        // 判重：按 SHA 查到已导入记录。
        assertNull("首次导入前无重复", repo.findTextbookBySha256(child.id, sha))
        repo.insertTextbook(
            TextbookEntity("tb-test-1", child.id, "自制数学", "自制", 5, 1, "测试版",
                sha, imported.relativePath, 3, 0,
                System.currentTimeMillis(), System.currentTimeMillis()),
        )
        val dup = repo.findTextbookBySha256(child.id, sha)
        assertNotNull("同一文件再次导入应判重命中", dup)
        assertEquals("tb-test-1", dup!!.id)
    }

    @Test
    fun deleteThenReimportSamePdf() = runBlocking {
        // 与 importNormalPdfDedup 拆开：run 46119061844/46125330942 的
        // libpdfium SIGSEGV 发生在二者合一的用例里，分不清是首次导入
        // 还是删除后重导入触发；拆开后下轮可定位。
        val repo = container().repository
        val store = container().textbookStore
        val child = repo.getFirstChild()!!
        val src = File(targetContext().cacheDir, "tb-normal.pdf")
        val bytes = makePdf(3, src)
        val sha = Hashing.sha256Hex(bytes)

        val imported = store.importPdf(Uri.fromFile(src), "tb-test-1", "textbook.pdf")
        assertEquals(3, imported.pageCount)
        repo.insertTextbook(
            TextbookEntity("tb-test-1", child.id, "自制数学", "自制", 5, 1, "测试版",
                sha, imported.relativePath, 3, 0,
                System.currentTimeMillis(), System.currentTimeMillis()),
        )

        // 删除后重新导入：记录与文件都清掉，可重新导入同一文件。
        repo.deleteTextbook("tb-test-1")
        store.deleteTextbookFiles("tb-test-1")
        assertNull(repo.findTextbookBySha256(child.id, sha))
        val again = store.importPdf(Uri.fromFile(src), "tb-test-2", "textbook.pdf")
        assertEquals(3, again.pageCount)
        assertEquals(sha, again.fileSha256)
    }

    @Test
    fun importDamagedPdfFailsWithoutOrphan() = runBlocking {
        val store = container().textbookStore
        val bad = File(targetContext().cacheDir, "tb-damaged.pdf")
        bad.writeBytes("这不是一个 PDF 文件".toByteArray())
        try {
            store.importPdf(Uri.fromFile(bad), "tb-bad-1", "textbook.pdf")
            fail("损坏的 PDF 应导入失败")
        } catch (e: Exception) {
            // 失败不留孤儿文件。
            val dir = File(targetContext().filesDir, "textbooks/tb-bad-1")
            assertTrue("损坏导入失败后不得留孤儿文件", !dir.exists() || dir.list()?.isEmpty() == true)
        }
    }

    @Test
    fun missingFileReportsErrorOnOpen() = runBlocking {
        val store = container().textbookStore
        val src = File(targetContext().cacheDir, "tb-missing.pdf")
        makePdf(2, src)
        val imported = store.importPdf(Uri.fromFile(src), "tb-missing-1", "textbook.pdf")
        assertEquals(2, imported.pageCount)
        // 模拟文件丢失：删掉私有目录里的文件，再打开应报错（上层据此给“文件缺失”提示）。
        val stored = store.resolve(imported.relativePath)
        assertTrue(stored.delete())
        try {
            store.openPageCount(stored)
            fail("缺失文件打开应抛错")
        } catch (e: Exception) {
            assertTrue(e is java.io.FileNotFoundException || e is IllegalStateException || e.message != null)
        }
    }

    @Test
    fun scannedStylePdfImportsAndReportsPages() = runBlocking {
        // “扫描式 PDF”：以图片页为主的 PDF（本用例用空白页 + 一行字模拟无文本层页面）。
        val store = container().textbookStore
        val src = File(targetContext().cacheDir, "tb-scanned.pdf")
        val doc = PdfDocument()
        repeat(2) { i ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
            page.canvas.drawColor(android.graphics.Color.LTGRAY)
            doc.finishPage(page)
        }
        val out = java.io.ByteArrayOutputStream()
        doc.writeTo(out)
        doc.close()
        src.writeBytes(out.toByteArray())
        val imported = store.importPdf(Uri.fromFile(src), "tb-scan-1", "textbook.pdf")
        assertEquals(2, imported.pageCount)
    }
}
