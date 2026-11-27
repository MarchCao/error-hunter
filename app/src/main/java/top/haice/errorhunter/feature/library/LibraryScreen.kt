package top.haice.errorhunter.feature.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import top.haice.errorhunter.data.local.KnowledgeNodeEntity
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.Routes
import kotlinx.coroutines.flow.first

/** S05 知识树与错题库：按节点递归筛选；草稿与已确认库明显区分。 */
@Composable
fun LibraryScreen(navController: NavController) {
    val container = LocalContainer.current
    val repo = container.repository
    var childId by remember { mutableStateOf<String?>(null) }
    var nodes by remember { mutableStateOf<List<KnowledgeNodeEntity>>(emptyList()) }
    var filterNodeId by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        childId = repo.getFirstChild()?.id
        nodes = repo.observeNodes("math-g5-v1").first()
    }
    val questionsFlow = remember(childId) { childId?.let { repo.observeQuestions(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList()) }
    val questions2 by questionsFlow.collectAsState(emptyList())

    val chapters = nodes.filter { it.parentId == null }
    val leafNodes = nodes.filter { it.isLeaf }
    val shown = questions2.filter { q ->
        filterNodeId == null || q.primaryNodeId == filterNodeId ||
            nodes.firstOrNull { it.id == q.primaryNodeId }?.parentId == filterNodeId
    }
    val filterName = filterNodeId?.let { id ->
        nodes.firstOrNull { it.id == id }?.name ?: "全部"
    } ?: "全部"

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text("知识树 / 错题库")
        Text("教材：人教版（暂定/待核对）· 知识树版本 math-g5-v1", modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = { menu = true }, Modifier.fillMaxWidth()) { Text("按知识点筛选：$filterName") }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("全部") }, onClick = { filterNodeId = null; menu = false })
            leafNodes.forEach { n ->
                DropdownMenuItem(text = { Text(n.name) }, onClick = { filterNodeId = n.id; menu = false })
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("章节：")
        chapters.forEach { c ->
            val count = questions2.count { q ->
                nodes.firstOrNull { it.id == q.primaryNodeId }?.parentId == c.id
            }
            Text("· ${c.name}（${count} 题）", modifier = Modifier.padding(start = 8.dp, top = 2.dp))
        }
        Spacer(Modifier.height(12.dp))
        if (shown.isEmpty()) {
            Text("暂无错题。去拍一道错题吧。")
        } else {
            shown.forEach { q ->
                OutlinedButton(
                    onClick = { navController.navigate(Routes.detail(q.id)) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("第 ${q.displayNo} 题：${q.stemText.take(28)}${if (q.status != "CONFIRMED") "【草稿】" else ""}")
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { navController.navigate(Routes.PDF) }, Modifier.fillMaxWidth()) { Text("导出 PDF 练习卷") }
    }
}
