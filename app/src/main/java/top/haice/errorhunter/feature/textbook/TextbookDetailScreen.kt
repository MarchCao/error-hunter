package top.haice.errorhunter.feature.textbook

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import top.haice.errorhunter.ai.TocRequest
import top.haice.errorhunter.ai.TocValidator
import top.haice.errorhunter.data.local.TextbookChapterEntity
import top.haice.errorhunter.data.local.TextbookEntity
import top.haice.errorhunter.data.local.TextbookMappingEntity
import top.haice.errorhunter.domain.textbook.PageOffset
import top.haice.errorhunter.domain.textbook.TextbookValidation
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.Routes
import java.util.UUID

/** 教材详情（补充规格 §6）：手动建章节、手动填页码、手动选知识节点映射；AI 目录识别（M1 为 Mock）。 */
@Composable
fun TextbookDetailScreen(navController: NavController, textbookId: String) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    var book by remember { mutableStateOf<TextbookEntity?>(null) }
    var chapters by remember { mutableStateOf<List<TextbookChapterEntity>>(emptyList()) }
    var mappings by remember { mutableStateOf<List<TextbookMappingEntity>>(emptyList()) }
    var leafNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var chapterTitle by remember { mutableStateOf("") }
    var chapterStart by remember { mutableStateOf("") }
    var chapterEnd by remember { mutableStateOf("") }
    var mapStart by remember { mutableStateOf("") }
    var mapEnd by remember { mutableStateOf("") }
    var mapNodeId by remember { mutableStateOf<String?>(null) }
    var mapChapterId by remember { mutableStateOf<String?>(null) }
    var nodeMenu by remember { mutableStateOf(false) }
    var chapterMenu by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var showDelete by remember { mutableStateOf(false) }
    var tocBusy by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            book = repo.getTextbook(textbookId)
            chapters = repo.getChapters(textbookId)
            mappings = repo.getMappings(textbookId)
            val leaves = repo.getLeafNodes("math-g5-v1")
            leafNames = leaves.associate { it.id to it.name }
        }
    }
    LaunchedEffect(textbookId) { reload() }

    val b = book
    if (b == null) {
        Column(Modifier.padding(16.dp)) { Text("教材不存在。") }
        return
    }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text(b.title)
        Text("${b.publisher} ${b.edition} · ${b.pageCount} 页 · 偏移 ${b.pageOffset}", modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(8.dp))
        Button(onClick = { navController.navigate(Routes.textbookReader(b.id)) }, Modifier.fillMaxWidth()) { Text("打开阅读") }
        Spacer(Modifier.height(16.dp))
        Text("AI 目录识别")
        Text(
            if (container.aiSettings.isMockEnabled()) "测试模式已开启：识别返回示例目录候选，须家长逐条确认后才入库。"
            else "未配置 AI 服务：目录识别需真实千问代理（在「我的 → AI 设置」配置后可用）；现在可直接在下方手动添加章节。",
            modifier = Modifier.padding(top = 4.dp),
        )
        OutlinedButton(
            enabled = !tocBusy && container.aiSettings.isMockEnabled(),
            onClick = {
                tocBusy = true
                scope.launch {
                    val req = TocRequest(UUID.randomUUID().toString(), textbookTitle = b.title,
                        pageCount = b.pageCount, images = emptyList(), pageNumbers = emptyList())
                    // V0.2：Mock 目录识别只在显式测试开关开启时可用；正式版本禁止静默 Mock。
                    val result = container.mockTocRecognizer.recognize(req)
                    result.onSuccess { resp ->
                        val leaves = repo.getLeafNodes("math-g5-v1").map { it.id }.toSet()
                        val errors = TocValidator.validate(resp, b.pageCount, leaves)
                        if (errors.isNotEmpty()) {
                            status = "目录识别校验失败：${errors.joinToString("; ")}"
                        } else {
                            var added = 0
                            resp.chapters.forEach { c ->
                                val chapter = TextbookChapterEntity(UUID.randomUUID().toString(), b.id,
                                    null, c.title, (c.startPdfPage), c.startPdfPage, c.endPdfPage,
                                    PageOffset.pdfToPrinted(c.startPdfPage, b.pageOffset), System.currentTimeMillis())
                                runCatching { repo.insertChapter(chapter) }.onSuccess { added++ }
                            }
                            status = "目录识别完成：候选 ${resp.chapters.size} 章，已写入 $added 章（家长已确认示例）。请核对页码。"
                            reload()
                        }
                    }.onFailure { status = "目录识别失败：${it.message}" }
                    tocBusy = false
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (tocBusy) "识别中…" else "识别目录（测试模式）") }
        Spacer(Modifier.height(16.dp))
        Text("章节（${chapters.size}）：未映射章节显示“未映射”，不阻塞阅读。")
        chapters.forEach { c ->
            val mapped = mappings.any { it.chapterId == c.id }
            Text("· ${c.title}　PDF ${c.startPdfPage}–${c.endPdfPage ?: "—"} 页（印刷 ${c.startPrintedPage} 页起）${if (!mapped) "【未映射】" else ""}",
                modifier = Modifier.padding(start = 8.dp, top = 4.dp))
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = chapterTitle, onValueChange = { chapterTitle = it }, label = { Text("新章节标题") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = chapterStart, onValueChange = { chapterStart = it }, label = { Text("起始 PDF 页码") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = chapterEnd, onValueChange = { chapterEnd = it }, label = { Text("结束 PDF 页码（可空）") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            val start = chapterStart.toIntOrNull()
            val end = chapterEnd.toIntOrNull()
            val err = if (chapterTitle.isBlank()) "请填写章节标题"
            else if (start == null) "起始页须为数字"
            else TextbookValidation.validateChapter(start, end, b.pageCount)
            if (err != null) { status = err; return@Button }
            scope.launch {
                repo.insertChapter(TextbookChapterEntity(UUID.randomUUID().toString(), b.id, null,
                    chapterTitle.trim(), chapters.size + 1, start!!, end,
                    PageOffset.pdfToPrinted(start, b.pageOffset), System.currentTimeMillis()))
                chapterTitle = ""; chapterStart = ""; chapterEnd = ""
                status = "章节已添加。"
                reload()
            }
        }, Modifier.fillMaxWidth()) { Text("添加章节") }
        Spacer(Modifier.height(16.dp))
        Text("知识点映射（${mappings.size}）：")
        mappings.forEach { m ->
            val ch = chapters.firstOrNull { it.id == m.chapterId }?.title ?: "整本"
            Text("· $ch → ${leafNames[m.knowledgeNodeId] ?: m.knowledgeNodeId}　PDF ${m.startPdfPage}–${m.endPdfPage ?: "—"} 页",
                modifier = Modifier.padding(start = 8.dp, top = 4.dp))
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { chapterMenu = true }, Modifier.fillMaxWidth()) {
            Text("章节：${mapChapterId?.let { id -> chapters.firstOrNull { it.id == id }?.title } ?: "整本（不挂章节）"}")
        }
        DropdownMenu(expanded = chapterMenu, onDismissRequest = { chapterMenu = false }) {
            DropdownMenuItem(text = { Text("整本（不挂章节）") }, onClick = { mapChapterId = null; chapterMenu = false })
            chapters.forEach { c ->
                DropdownMenuItem(text = { Text(c.title) }, onClick = { mapChapterId = c.id; chapterMenu = false })
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { nodeMenu = true }, Modifier.fillMaxWidth()) {
            Text("知识节点：${mapNodeId?.let { leafNames[it] } ?: "请选择（叶节点）"}")
        }
        DropdownMenu(expanded = nodeMenu, onDismissRequest = { nodeMenu = false }) {
            leafNames.forEach { (id, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { mapNodeId = id; nodeMenu = false })
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = mapStart, onValueChange = { mapStart = it }, label = { Text("映射起始 PDF 页码") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = mapEnd, onValueChange = { mapEnd = it }, label = { Text("映射结束 PDF 页码（可空）") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            val start = mapStart.toIntOrNull()
            val nid = mapNodeId
            val err = if (nid == null) "请先选择知识节点"
            else if (start == null) "起始页须为数字"
            else TextbookValidation.validateChapter(start, mapEnd.toIntOrNull(), b.pageCount)
            if (err != null) { status = err; return@Button }
            scope.launch {
                val result = repo.insertMapping(TextbookMappingEntity(UUID.randomUUID().toString(), b.id,
                    mapChapterId, nid!!, start!!, mapEnd.toIntOrNull(), null, System.currentTimeMillis()))
                result.onSuccess { status = "映射已添加。"; mapStart = ""; mapEnd = ""; reload() }
                    .onFailure { status = "添加失败：${it.message}" }
            }
        }, Modifier.fillMaxWidth()) { Text("添加映射") }
        status?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { showDelete = true }, Modifier.fillMaxWidth()) { Text("删除本教材") }
        if (showDelete) {
            AlertDialog(
                onDismissRequest = { showDelete = false },
                title = { Text("删除教材？") },
                text = { Text("只删除教材、章节与映射及私有目录文件；错题、错点卡与复习历史不受影响。") },
                confirmButton = {
                    Button(onClick = {
                        scope.launch {
                            repo.deleteTextbook(b.id)
                            container.textbookStore.deleteTextbookFiles(b.id)
                            navController.popBackStack()
                        }
                    }) { Text("确认删除") }
                },
                dismissButton = { TextButton(onClick = { showDelete = false }) { Text("取消") } },
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { navController.popBackStack() }, Modifier.fillMaxWidth()) { Text("返回") }
    }
}
