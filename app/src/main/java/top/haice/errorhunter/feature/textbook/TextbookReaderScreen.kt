package top.haice.errorhunter.feature.textbook

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.haice.errorhunter.data.local.TextbookChapterEntity
import top.haice.errorhunter.data.local.TextbookEntity
import top.haice.errorhunter.domain.textbook.PageOffset
import top.haice.errorhunter.ui.LocalContainer
import java.io.File

/** 教材阅读器（补充规格 §3）：原生 PdfRenderer 离线阅读；翻页、缩放（按钮重绘）、指定印刷页码跳转；反查当前页章节/节点。 */
@Composable
fun TextbookReaderScreen(navController: NavController, textbookId: String, initialPage: Int?) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    var book by remember { mutableStateOf<TextbookEntity?>(null) }
    var pdfPage by remember { mutableStateOf(initialPage?.coerceIn(1, Int.MAX_VALUE) ?: 1) } // 1-based PDF 页码
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var zoom by remember { mutableStateOf(1.0f) }
    var jumpText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var pageChapters by remember { mutableStateOf<List<TextbookChapterEntity>>(emptyList()) }
    var pageNodes by remember { mutableStateOf<List<String>>(emptyList()) }
    var nodeNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    fun render(file: File, page: Int, scale: Float) {
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (page !in 1..renderer.pageCount) return@withContext null
                        renderer.openPage(page - 1).use { p ->
                            val w = (p.width * scale).toInt().coerceAtLeast(1)
                            val h = (p.height * scale).toInt().coerceAtLeast(1)
                            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                                p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        }
                    }
                }
            }
            bitmap?.recycle()
            bitmap = bmp
            val (ch, nodes) = repo.lookupPage(textbookId, page)
            pageChapters = ch
            pageNodes = nodes
            if (nodeNames.isEmpty()) {
                nodeNames = repo.getLeafNodes("math-g5-v1").associate { it.id to it.name }
            }
        }
    }

    LaunchedEffect(textbookId) {
        val b = repo.getTextbook(textbookId)
        book = b
        if (b != null) {
            val file = container.textbookStore.resolve(b.filePath)
            if (!file.exists()) { status = "教材文件缺失。"; return@LaunchedEffect }
            pdfPage = pdfPage.coerceIn(1, b.pageCount)
            render(file, pdfPage, zoom)
        }
    }
    val b = book
    if (b == null) {
        Column(Modifier.padding(16.dp)) { Text("教材不存在。") }
        return
    }
    val file = container.textbookStore.resolve(b.filePath)
    fun goTo(page: Int) {
        if (page !in 1..b.pageCount) { status = "页码超出范围（1–${b.pageCount}）。"; return }
        pdfPage = page
        render(file, page, zoom)
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text("${b.title}　第 $pdfPage / ${b.pageCount} 页（PDF 页码；印刷第 ${PageOffset.pdfToPrinted(pdfPage, b.pageOffset)} 页）")
        Spacer(Modifier.height(8.dp))
        Row {
            OutlinedButton(onClick = { goTo(pdfPage - 1) }, enabled = pdfPage > 1) { Text("上一页") }
            OutlinedButton(onClick = { goTo(pdfPage + 1) }, enabled = pdfPage < b.pageCount) { Text("下一页") }
        }
        Spacer(Modifier.height(8.dp))
        Row {
            OutlinedButton(onClick = { zoom = 1.0f; render(file, pdfPage, zoom) }) { Text(if (zoom == 1.0f) "● 100%" else "100%") }
            OutlinedButton(onClick = { zoom = 1.5f; render(file, pdfPage, zoom) }) { Text(if (zoom == 1.5f) "● 150%" else "150%") }
            OutlinedButton(onClick = { zoom = 2.0f; render(file, pdfPage, zoom) }) { Text(if (zoom == 2.0f) "● 200%" else "200%") }
        }
        Spacer(Modifier.height(8.dp))
        Row {
            OutlinedTextField(value = jumpText, onValueChange = { jumpText = it }, label = { Text("印刷页码") }, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = {
                val printed = jumpText.toIntOrNull()
                if (printed == null) { status = "请输入数字页码。"; return@OutlinedButton }
                goTo(PageOffset.printedToPdf(printed, b.pageOffset))
            }) { Text("跳转") }
        }
        status?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(8.dp))
        bitmap?.let { bmp ->
            Image(bmp.asImageBitmap(), contentDescription = "第 $pdfPage 页", modifier = Modifier.fillMaxWidth())
        } ?: Text("正在渲染…")
        Spacer(Modifier.height(8.dp))
        Text("本页覆盖：")
        if (pageChapters.isEmpty() && pageNodes.isEmpty()) {
            Text("本页暂无章节或知识点映射。")
        } else {
            pageChapters.forEach { Text("· 章节：${it.title}") }
            pageNodes.forEach { Text("· 知识点：${nodeNames[it] ?: it}") }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { navController.popBackStack() }, Modifier.fillMaxWidth()) { Text("返回") }
    }
}
