package top.haice.errorhunter.feature.textbook

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import top.haice.errorhunter.data.local.TextbookEntity
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.Routes
import java.util.UUID

/** 教材管理（补充规格 §2）：SAF 导入 PDF → 复制到私有目录 → SHA-256 判重 → 元数据编辑。 */
@Composable
fun TextbookListScreen(navController: NavController) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    var childId by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var publisher by remember { mutableStateOf("") }
    var edition by remember { mutableStateOf("") }
    var offsetText by remember { mutableStateOf("0") }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { childId = repo.getFirstChild()?.id }
    val booksFlow = remember(childId) { childId?.let { repo.observeTextbooks(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList()) }
    val books by booksFlow.collectAsState(emptyList())

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) { status = "已取消选择。"; return@rememberLauncherForActivityResult }
        val cid = childId ?: return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val id = UUID.randomUUID().toString()
            val offset = offsetText.toIntOrNull() ?: 0
            runCatching {
                val imported = container.textbookStore.importPdf(uri, id, "textbook.pdf")
                val dup = repo.findTextbookBySha256(cid, imported.fileSha256)
                if (dup != null) {
                    container.textbookStore.deleteTextbookFiles(id)
                    throw IllegalStateException("疑似重复：已导入过相同文件（${dup.title}），本次未保留。")
                }
                val book = TextbookEntity(
                    id = id, childId = cid,
                    title = title.ifBlank { "数学（五年级）" },
                    publisher = publisher, grade = 5, term = 1, edition = edition,
                    fileSha256 = imported.fileSha256, filePath = imported.relativePath,
                    pageCount = imported.pageCount, pageOffset = offset,
                    importedAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis(),
                )
                repo.insertTextbook(book)
                status = "已导入：${book.title}，共 ${imported.pageCount} 页。可直接阅读，不必先映射完。"
                title = ""; publisher = ""; edition = ""
            }.onFailure { status = "导入失败：${it.message}" }
            busy = false
        }
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text("教材管理")
        Text("从本机导入教材 PDF（仅在自有设备上导入真实教材；真实教材文件绝不进 Git、不上传）。导入后可直接阅读。", modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("教材名称") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = publisher, onValueChange = { publisher = it }, label = { Text("出版社") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = edition, onValueChange = { edition = it }, label = { Text("版次") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = offsetText, onValueChange = { offsetText = it }, label = { Text("正文页码偏移量（PDF 页码 = 印刷页码 + 偏移，可为负）") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Button(
            enabled = !busy,
            onClick = { picker.launch(arrayOf("application/pdf")) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "导入中…" else "选择 PDF 导入") }
        status?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(16.dp))
        if (books.isEmpty()) {
            Text("暂无教材。")
        } else {
            books.forEach { b ->
                OutlinedButton(
                    onClick = { navController.navigate(Routes.textbookDetail(b.id)) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("${b.title} · ${b.pageCount} 页 · 偏移 ${b.pageOffset}") }
                Spacer(Modifier.height(6.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { navController.popBackStack() }, Modifier.fillMaxWidth()) { Text("返回") }
    }
}
