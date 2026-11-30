package top.haice.errorhunter.feature.library

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import kotlinx.serialization.json.Json
import top.haice.errorhunter.ai.ErrorTypes
import top.haice.errorhunter.data.local.ErrorSummaryEntity
import top.haice.errorhunter.data.local.QuestionEntity
import top.haice.errorhunter.data.local.ReviewHistoryEntity
import top.haice.errorhunter.data.local.ReviewStateEntity
import top.haice.errorhunter.domain.ReviewEngine
import top.haice.errorhunter.domain.textbook.TextbookJump
import top.haice.errorhunter.platform.isVerifiedCleanImagePath
import top.haice.errorhunter.ui.EhCard
import top.haice.errorhunter.ui.EhErrorState
import top.haice.errorhunter.ui.EhLoadingState
import top.haice.errorhunter.ui.EhPagePadding
import top.haice.errorhunter.ui.EhSectionTitle
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.ScreenTitle
import top.haice.errorhunter.ui.theme.EhColors
import top.haice.errorhunter.ui.toImageBitmap

/** V0.2 错题详情（家长端）：题面、原始作答、答案、错点卡、教材关联、复习进度六区。 */
@Composable
fun QuestionDetailScreen(navController: NavController, questionId: String) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    var question by remember { mutableStateOf<QuestionEntity?>(null) }
    var summary by remember { mutableStateOf<ErrorSummaryEntity?>(null) }
    var state by remember { mutableStateOf<ReviewStateEntity?>(null) }
    var history by remember { mutableStateOf<List<ReviewHistoryEntity>>(emptyList()) }
    var jumps by remember { mutableStateOf<List<TextbookJump>>(emptyList()) }
    var nodeName by remember { mutableStateOf<String?>(null) }
    var originalImages by remember { mutableStateOf<List<String>>(emptyList()) }
    var originalAnswer by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(questionId) {
        val q = repo.getQuestion(questionId)
        question = q
        if (q != null) {
            summary = repo.getErrorSummary(questionId)
            state = repo.getReviewState(questionId)
            history = repo.getReviewHistory(questionId)
            nodeName = q.primaryNodeId?.let { repo.getNode(it)?.name }
            jumps = q.primaryNodeId?.let { repo.getTextbookJumps(it) } ?: emptyList()
            val attempts = repo.getAttempts(questionId)
            val json = Json { ignoreUnknownKeys = true }
            originalImages = attempts.flatMap { a ->
                runCatching { json.decodeFromString<List<String>>(a.originalImagePathsJson) }.getOrDefault(emptyList())
            }
            originalAnswer = attempts.firstOrNull()?.originalAnswer
        }
        loaded = true
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = EhPagePadding),
    ) {
        if (!loaded) {
            EhLoadingState("正在加载…")
            return@Column
        }
        val q = question
        if (q == null) {
            EhErrorState("题目不存在。") { navController.popBackStack() }
            return@Column
        }
        ScreenTitle("第 ${q.displayNo} 题")
        RowStatus(q)
        Spacer(Modifier.height(12.dp))

        // 一、题面（干净题图；无干净题图时只显示题干文字）
        EhSectionTitle("题面")
        Spacer(Modifier.height(8.dp))
        EhCard {
            Text(q.stemText, style = MaterialTheme.typography.bodyLarge)
            nodeName?.let {
                Spacer(Modifier.height(4.dp))
                Text("知识点：$it", style = MaterialTheme.typography.bodyMedium, color = EhColors.TextSecondary)
            }
            // “题面”只展示来源已确认的净题图（小g 裁决 7265618875）：历史字段
            // 有值不等于可信，来源不明的旧值不在此以“干净题图”名义展示；
            // 家长端原始证据在下方“原始作答”区（attempt 记录）仍可见。
            q.cleanImagePath?.takeIf { isVerifiedCleanImagePath(it) }?.let { rel ->
                Spacer(Modifier.height(8.dp))
                container.fileStore.resolve(rel).toImageBitmap()?.let { bmp ->
                    Image(bmp, contentDescription = "干净题图", modifier = Modifier.fillMaxWidth())
                }
            }
        }

        // 二、原始作答（家长端可见；学生端永不展示）
        Spacer(Modifier.height(16.dp))
        EhSectionTitle("原始作答")
        Spacer(Modifier.height(8.dp))
        EhCard {
            originalAnswer?.let { Text("孩子写的答案：$it", style = MaterialTheme.typography.bodyLarge) }
            if (originalImages.isEmpty() && originalAnswer == null) {
                Text("无原始作答记录。", style = MaterialTheme.typography.bodyMedium, color = EhColors.TextSecondary)
            } else {
                originalImages.forEach { rel ->
                    Spacer(Modifier.height(8.dp))
                    container.fileStore.resolve(rel).toImageBitmap()?.let { bmp ->
                        Image(bmp, contentDescription = "原始作答图", modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        // 三、答案
        Spacer(Modifier.height(16.dp))
        EhSectionTitle("答案")
        Spacer(Modifier.height(8.dp))
        EhCard {
            Text("正确答案：${q.correctAnswer ?: "—"}", style = MaterialTheme.typography.bodyLarge)
            summary?.let { s ->
                if (s.tip != null) {
                    Spacer(Modifier.height(4.dp))
                    Text("提示：${s.tip}", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        // 四、错点卡
        Spacer(Modifier.height(16.dp))
        EhSectionTitle("错点卡")
        Spacer(Modifier.height(8.dp))
        summary?.let { s ->
            EhCard {
                Text("错点类型：${ErrorTypes.LABELS[s.errorType] ?: s.errorType}", style = MaterialTheme.typography.titleMedium)
                s.observedError?.let { Text("观察到的错误：$it", style = MaterialTheme.typography.bodyMedium) }
                s.possibleCause?.let { Text("可能原因：$it", style = MaterialTheme.typography.bodyMedium) }
                s.correctAction?.let { Text("下次注意：$it", style = MaterialTheme.typography.bodyMedium) }
                s.confidence?.let {
                    Spacer(Modifier.height(4.dp))
                    Text("AI 置信度：${(it * 100).toInt()}%（仅供参考）", style = MaterialTheme.typography.bodySmall)
                }
            }
        } ?: EhCard {
            Text("暂无错点卡（手动录入或尚未确认）。", style = MaterialTheme.typography.bodyMedium, color = EhColors.TextSecondary)
        }

        // 五、教材关联（补充规格 §7）：有映射才显示
        if (jumps.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            EhSectionTitle("教材关联")
            Spacer(Modifier.height(8.dp))
            jumps.forEach { j ->
                EhCard(onClick = { navController.navigate("textbook_reader/${j.textbookId}?page=${j.startPdfPage}") }) {
                    Text("${j.textbookTitle} · ${j.chapterTitle ?: "整本"} · 第 ${j.startPrintedPage} 页", style = MaterialTheme.typography.bodyLarge)
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        // 六、复习进度
        Spacer(Modifier.height(16.dp))
        EhSectionTitle("复习进度")
        Spacer(Modifier.height(8.dp))
        EhCard {
            state?.let {
                Text(
                    "复习状态：${ReviewEngine.stageLabel(it.stage)}（阶段 ${it.stage}/4）",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text("下次复习：${it.nextReviewDate ?: "已掌握"}", style = MaterialTheme.typography.bodyMedium)
            } ?: Text("尚未开始复习。", style = MaterialTheme.typography.bodyMedium)
            if (history.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("复习历史：", style = MaterialTheme.typography.titleMedium)
                history.forEach { h ->
                    Text("· ${h.source} ${h.result}（${h.stageBefore}→${h.stageAfter}）", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { navController.navigate("review/${q.id}") },
                modifier = Modifier.fillMaxWidth(),
                enabled = q.status == "CONFIRMED",
            ) { Text("开始复习这道题") }
        }

        msg?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = EhColors.Primary)
        }

        Spacer(Modifier.height(16.dp))
        if (q.status == "CONFIRMED") {
            OutlinedButton(onClick = {
                scope.launch {
                    repo.reopenForNewError(q.id)
                    msg = "已重新开启复习周期（新错题再次发生）。"
                    state = repo.getReviewState(q.id)
                }
            }, Modifier.fillMaxWidth()) { Text("作为新错题重新开启复习") }
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(onClick = {
            scope.launch {
                repo.archiveQuestion(q.id)
                msg = "已归档（退出复习队列，记录保留）。"
                navController.popBackStack()
            }
        }, Modifier.fillMaxWidth()) { Text("归档") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { showDelete = true }, Modifier.fillMaxWidth()) { Text("彻底删除") }
        if (showDelete) {
            AlertDialog(
                onDismissRequest = { showDelete = false },
                title = { Text("彻底删除？") },
                text = { Text("将删除本题及全部作答证据、错点卡与复习历史，已导出到外部的文件无法自动撤回。") },
                confirmButton = {
                    Button(onClick = {
                        scope.launch {
                            q.cleanImagePath?.let { container.fileStore.delete(it) }
                            repo.deleteQuestion(q.id)
                            navController.popBackStack()
                        }
                    }) { Text("确认删除") }
                },
                dismissButton = { TextButton(onClick = { showDelete = false }) { Text("取消") } },
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun RowStatus(q: QuestionEntity) {
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth()) {
        Text(
            if (q.status == "CONFIRMED") "已确认" else "草稿",
            style = MaterialTheme.typography.bodyMedium,
            color = if (q.status == "CONFIRMED") EhColors.Correct else EhColors.AccentAmber,
        )
        Spacer(Modifier.weight(1f))
        if (q.source == "mock") {
            Text("模拟数据", style = MaterialTheme.typography.bodyMedium, color = EhColors.AccentAmber)
        } else if (q.source == "real") {
            Text("真实 AI 分析", style = MaterialTheme.typography.bodyMedium, color = EhColors.Primary)
        } else {
            Text("手动录入", style = MaterialTheme.typography.bodyMedium, color = EhColors.TextSecondary)
        }
    }
}
