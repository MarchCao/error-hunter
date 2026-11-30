package top.haice.errorhunter.feature.review

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import top.haice.errorhunter.data.local.ReviewStateEntity
import top.haice.errorhunter.domain.ReviewEngine
import top.haice.errorhunter.platform.isVerifiedCleanImagePath
import top.haice.errorhunter.ui.EhCard
import top.haice.errorhunter.ui.EhErrorState
import top.haice.errorhunter.ui.EhLoadingState
import top.haice.errorhunter.ui.EhPagePadding
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.ScreenTitle
import top.haice.errorhunter.ui.theme.EhColors
import top.haice.errorhunter.ui.toImageBitmap
import java.util.UUID

/** S06 学生复习：先只显示干净题面；提示/答案打开即记录；提交后给反馈。学生默认不显示提示或答案。 */
@Composable
fun ReviewScreen(navController: NavController, questionId: String) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    var question by remember { mutableStateOf<QuestionEntity?>(null) }
    var summary by remember { mutableStateOf<ErrorSummaryEntity?>(null) }
    var state by remember { mutableStateOf<ReviewStateEntity?>(null) }
    var jumps by remember { mutableStateOf<List<top.haice.errorhunter.domain.textbook.TextbookJump>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var hintShown by remember { mutableStateOf(false) }
    var answerShown by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(questionId) {
        question = repo.getQuestion(questionId)
        summary = repo.getErrorSummary(questionId)
        state = repo.getReviewState(questionId)
        jumps = question?.primaryNodeId?.let { repo.getTextbookJumps(it) } ?: emptyList()
        loaded = true
    }
    if (!loaded) {
        EhLoadingState("正在加载题目…")
        return
    }
    val q = question
    if (q == null) {
        EhErrorState("题目不存在。") { navController.popBackStack() }
        return
    }
    fun submit(result: ReviewEngine.ReviewResult) {
        scope.launch {
            val applied = repo.submitReview(q.id, "APP", result, hintShown, answerShown, null, null, UUID.randomUUID().toString())
            val s = repo.getReviewState(q.id)
            state = s
            feedback = if (!applied) "这道题已经提交过了，没有重复记分。"
            else when (s?.stage) {
                4 -> "太棒了！这道题已经掌握啦。"
                else -> "已记录。下次复习：${s?.nextReviewDate ?: "—"}。"
            }
            done = true
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = EhPagePadding),
    ) {
        ScreenTitle("第 ${q.displayNo} 题")
        EhCard {
            Text(q.stemText, style = MaterialTheme.typography.bodyLarge)
            // 学生复习页只读来源已确认的净题图（小g 裁决 7265618875）：
            // 历史 cleanImagePath 有值不等于可信，来源不明的旧值不展示。
            q.cleanImagePath?.takeIf { isVerifiedCleanImagePath(it) }?.let { rel ->
                Spacer(Modifier.height(8.dp))
                container.fileStore.resolve(rel).toImageBitmap()?.let { bmp ->
                    Image(bmp, contentDescription = "题图", modifier = Modifier.fillMaxWidth())
                }
            }
        }
        if (jumps.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("相关教材：", style = MaterialTheme.typography.titleLarge)
            jumps.forEach { j ->
                OutlinedButton(
                    onClick = { navController.navigate("textbook_reader/${j.textbookId}?page=${j.startPdfPage}") },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("${j.textbookTitle} · ${j.chapterTitle ?: "整本"} · 第 ${j.startPrintedPage} 页") }
                Spacer(Modifier.height(6.dp))
            }
        }
        if (!done) {
            Spacer(Modifier.height(16.dp))
            if (!hintShown) {
                OutlinedButton(onClick = { hintShown = true }, Modifier.fillMaxWidth()) { Text("查看提示") }
            } else {
                EhCard { Text("提示：${summary?.tip ?: "再想一想上次错在哪里。"}", style = MaterialTheme.typography.bodyLarge) }
            }
            Spacer(Modifier.height(8.dp))
            if (!answerShown) {
                OutlinedButton(onClick = { answerShown = true }, Modifier.fillMaxWidth()) { Text("查看答案") }
            } else {
                EhCard {
                    Text("正确答案：${q.correctAnswer ?: "—"}", style = MaterialTheme.typography.bodyLarge)
                    Text("（查看答案后，本次不能记为独立做对。）", style = MaterialTheme.typography.bodyMedium, color = EhColors.TextSecondary)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("做完后，请诚实选择：", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Button(onClick = { submit(ReviewEngine.ReviewResult.SOLO_OK) }, Modifier.fillMaxWidth()) { Text("独立做对了") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { submit(ReviewEngine.ReviewResult.HINT_OK) }, Modifier.fillMaxWidth()) { Text("看提示后做对了") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { submit(ReviewEngine.ReviewResult.WRONG) }, Modifier.fillMaxWidth()) { Text("做错了") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { submit(ReviewEngine.ReviewResult.UNKNOWN) }, Modifier.fillMaxWidth()) { Text("不会，需要家长讲解") }
        } else {
            Spacer(Modifier.height(16.dp))
            feedback?.let { Text(it) }
            Spacer(Modifier.height(16.dp))
            Button(onClick = { navController.popBackStack() }, Modifier.fillMaxWidth()) { Text("返回") }
        }
    }
}
