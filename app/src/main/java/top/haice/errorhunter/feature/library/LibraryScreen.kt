package top.haice.errorhunter.feature.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import kotlinx.coroutines.flow.first
import top.haice.errorhunter.data.local.KnowledgeNodeEntity
import top.haice.errorhunter.data.local.QuestionEntity
import top.haice.errorhunter.ui.EhCard
import top.haice.errorhunter.ui.EhEmptyState
import top.haice.errorhunter.ui.EhLoadingState
import top.haice.errorhunter.ui.EhPagePadding
import top.haice.errorhunter.ui.EhSectionTitle
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.Routes
import top.haice.errorhunter.ui.ScreenTitle
import top.haice.errorhunter.ui.theme.EhColors

/** V0.2 错题库：全部错题 / 知识树两种浏览；搜索、状态筛选、模拟打标、批量打印入口。 */
@Composable
fun LibraryScreen(navController: NavController) {
    val container = LocalContainer.current
    val repo = container.repository
    var childId by remember { mutableStateOf<String?>(null) }
    var nodes by remember { mutableStateOf<List<KnowledgeNodeEntity>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(LibraryMode.ALL) }
    var query by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf(StatusFilter.ALL) }
    var statusMenu by remember { mutableStateOf(false) }
    var expandedChapter by remember { mutableStateOf<String?>(null) }
    var treeNodeId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        childId = repo.getFirstChild()?.id
        nodes = repo.observeNodes("math-g5-v1").first()
        loaded = true
    }
    val questionsFlow = remember(childId) {
        childId?.let { repo.observeQuestions(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }
    val questions by questionsFlow.collectAsState(emptyList())

    val chapters = nodes.filter { it.parentId == null }
    val leafNodes = nodes.filter { it.isLeaf }
    val nodeById = nodes.associateBy { it.id }

    fun matchesStatus(q: QuestionEntity): Boolean = when (statusFilter) {
        StatusFilter.ALL -> true
        StatusFilter.DRAFT -> q.status != "CONFIRMED"
        StatusFilter.CONFIRMED -> q.status == "CONFIRMED"
        StatusFilter.MOCK -> q.source == "mock"
    }
    fun matchesQuery(q: QuestionEntity): Boolean =
        query.isBlank() || q.stemText.contains(query, ignoreCase = true) ||
            (q.correctAnswer?.contains(query, ignoreCase = true) == true)

    val shown = questions.filter { q ->
        matchesStatus(q) && matchesQuery(q) &&
            (mode == LibraryMode.ALL || treeNodeId == null ||
                q.primaryNodeId == treeNodeId || nodeById[q.primaryNodeId]?.parentId == treeNodeId)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = EhPagePadding),
    ) {
        ScreenTitle("错题本")
        Text(
            "教材：人教版（暂定/待核对）· 知识树版本 math-g5-v1",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(12.dp))

        // 浏览方式切换
        Row(Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { mode = LibraryMode.ALL },
                modifier = Modifier.weight(1f),
            ) { Text(if (mode == LibraryMode.ALL) "● 全部错题" else "全部错题") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = { mode = LibraryMode.TREE },
                modifier = Modifier.weight(1f),
            ) { Text(if (mode == LibraryMode.TREE) "● 知识树" else "知识树") }
        }
        Spacer(Modifier.height(12.dp))

        // 搜索 + 状态筛选
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("搜索题干 / 答案") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { statusMenu = true }, modifier = Modifier.weight(1f)) {
                Text("状态：${statusFilter.label}")
            }
            DropdownMenu(expanded = statusMenu, onDismissRequest = { statusMenu = false }) {
                StatusFilter.entries.forEach { f ->
                    DropdownMenuItem(
                        text = { Text(f.label) },
                        onClick = { statusFilter = f; statusMenu = false },
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { navController.navigate(Routes.PDF) },
                modifier = Modifier.weight(1f),
                enabled = questions.any { it.status == "CONFIRMED" },
            ) { Text("批量打印") }
        }
        Spacer(Modifier.height(16.dp))

        if (!loaded) {
            EhLoadingState("正在加载错题库…")
            return@Column
        }

        // 知识树浏览：章节可展开，叶节点带题数
        if (mode == LibraryMode.TREE) {
            EhSectionTitle("知识树")
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { treeNodeId = null },
                    modifier = Modifier.weight(1f),
                ) { Text(if (treeNodeId == null) "● 全部" else "全部") }
            }
            Spacer(Modifier.height(8.dp))
            chapters.forEach { c ->
                val chapterCount = questions.count { q ->
                    nodeById[q.primaryNodeId]?.parentId == c.id
                }
                EhCard(onClick = {
                    expandedChapter = if (expandedChapter == c.id) null else c.id
                }) {
                    Text("${c.name}（$chapterCount 题）", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(8.dp))
                if (expandedChapter == c.id) {
                    leafNodes.filter { it.parentId == c.id }.forEach { n ->
                        val nCount = questions.count { it.primaryNodeId == n.id }
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp)) {
                            OutlinedButton(
                                onClick = { treeNodeId = if (treeNodeId == n.id) null else n.id },
                                modifier = Modifier.weight(1f),
                            ) { Text("${if (treeNodeId == n.id) "● " else ""}${n.name}（$nCount）") }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // 题目列表
        EhSectionTitle("错题（${shown.size} 道）")
        Spacer(Modifier.height(8.dp))
        if (shown.isEmpty()) {
            EhEmptyState(
                if (questions.isEmpty()) "暂无错题。去拍一道错题吧。" else "没有符合条件的错题。",
                actionLabel = if (questions.isEmpty()) "拍照录题" else null,
                onAction = if (questions.isEmpty()) ({ navController.navigate(Routes.CAPTURE) }) else null,
            )
        } else {
            shown.forEach { q ->
                EhCard(onClick = { navController.navigate(Routes.detail(q.id)) }) {
                    Row(Modifier.fillMaxWidth()) {
                        Text("第 ${q.displayNo} 题", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.weight(1f))
                        if (q.source == "mock") {
                            Text("模拟数据", style = MaterialTheme.typography.bodySmall, color = EhColors.AccentAmber)
                        } else if (q.status != "CONFIRMED") {
                            Text("草稿", style = MaterialTheme.typography.bodySmall, color = EhColors.AccentAmber)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(q.stemText.take(80), style = MaterialTheme.typography.bodyMedium)
                    nodeById[q.primaryNodeId]?.let { n ->
                        Spacer(Modifier.height(4.dp))
                        Text(n.name, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

private enum class LibraryMode { ALL, TREE }

private enum class StatusFilter(val label: String) {
    ALL("全部"), DRAFT("草稿"), CONFIRMED("已确认"), MOCK("模拟数据"),
}
