package top.haice.errorhunter.feature.library

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import top.haice.errorhunter.data.local.ErrorSummaryEntity
import top.haice.errorhunter.data.local.QuestionEntity
import top.haice.errorhunter.data.local.ReviewHistoryEntity
import top.haice.errorhunter.data.local.ReviewStateEntity
import top.haice.errorhunter.domain.ReviewEngine
import top.haice.errorhunter.domain.textbook.TextbookJump
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.toImageBitmap

/** S05 错题详情：题干、错点卡、复习状态、历史；教材跳转入口（补充规格 §7）。 */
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
        }
    }

    val q = question
    if (q == null) {
        Column(Modifier.padding(16.dp)) { Text("题目不存在。") }
        return
    }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text("第 ${q.displayNo} 题　${if (q.status == "CONFIRMED") "已确认" else "草稿"}")
        Spacer(Modifier.height(8.dp))
        Text("题干：${q.stemText}")
        nodeName?.let { Text("知识点：$it", modifier = Modifier.padding(top = 4.dp)) }
        q.correctAnswer?.let { Text("正确答案：$it", modifier = Modifier.padding(top = 4.dp)) }
        state?.let {
            Text("复习状态：${ReviewEngine.stageLabel(it.stage)}（阶段 ${it.stage}/4）　下次：${it.nextReviewDate ?: "已掌握"}",
                modifier = Modifier.padding(top = 4.dp))
        }
        // 原图（家长端可见；学生端永不展示原错误图）
        q.cleanImagePath?.let { rel ->
            Spacer(Modifier.height(8.dp))
            container.fileStore.resolve(rel).toImageBitmap()?.let { bmp ->
                Image(bmp, contentDescription = "题图", modifier = Modifier.fillMaxWidth())
            }
        }
        summary?.let { s ->
            Spacer(Modifier.height(12.dp))
            Text("错点卡")
            Text("错点类型：${top.haice.errorhunter.ai.ErrorTypes.LABELS[s.errorType] ?: s.errorType}")
            s.observedError?.let { Text("观察到的错误：$it") }
            s.possibleCause?.let { Text("可能原因：$it") }
            s.correctAction?.let { Text("下次注意：$it") }
            s.tip?.let { Text("提示：$it") }
            s.confidence?.let { Text("AI 置信度：${(it * 100).toInt()}%（仅供参考）") }
        }
        // 教材跳转入口（补充规格 §7）：有映射才显示
        if (jumps.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("教材跳转：")
            jumps.forEach { j ->
                OutlinedButton(
                    onClick = { navController.navigate("textbook_reader/${j.textbookId}?page=${j.startPdfPage}") },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("${j.textbookTitle} · ${j.chapterTitle ?: "整本"} · 第 ${j.startPrintedPage} 页") }
                Spacer(Modifier.height(6.dp))
            }
        }
        if (history.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("复习历史：")
            history.forEach { h ->
                Text("· ${h.source} ${h.result}（${h.stageBefore}→${h.stageAfter}）", modifier = Modifier.padding(start = 8.dp, top = 2.dp))
            }
        }
        msg?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(16.dp))
        if (q.status == "CONFIRMED") {
            OutlinedButton(onClick = {
                scope.launch { repo.reopenForNewError(q.id); msg = "已重新开启复习周期（新错题再次发生）。"; state = repo.getReviewState(q.id) }
            }, Modifier.fillMaxWidth()) { Text("作为新错题重新开启复习") }
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(onClick = {
            scope.launch { repo.archiveQuestion(q.id); msg = "已归档（退出复习队列，记录保留）。"; navController.popBackStack() }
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
    }
}
