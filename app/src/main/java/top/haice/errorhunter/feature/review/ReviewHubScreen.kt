package top.haice.errorhunter.feature.review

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.flow.first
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

/**
 * V0.2 复习专区（底部导航“复习”入口，家长视角）：
 * 今日任务、当天新错题订正、自由练习、学习进步。
 * 学生做题仍走学生模式（StudentHomeScreen → ReviewScreen），此处只做任务组织与入口。
 */
@Composable
fun ReviewHubScreen(navController: NavController) {
    val container = LocalContainer.current
    val repo = container.repository
    var loaded by remember { mutableStateOf(false) }
    var due by remember { mutableStateOf<List<QuestionEntity>>(emptyList()) }
    var fresh by remember { mutableStateOf<List<QuestionEntity>>(emptyList()) }
    var totalConfirmed by remember { mutableStateOf(0) }
    var mastered by remember { mutableStateOf(0) }
    var allConfirmed by remember { mutableStateOf<List<QuestionEntity>>(emptyList()) }

    LaunchedEffect(Unit) {
        val child = repo.getFirstChild()
        if (child != null) {
            due = repo.todayQueue(child.id)
            val all = repo.observeQuestions(child.id).first()
            val confirmed = all.filter { it.status == "CONFIRMED" }
            totalConfirmed = confirmed.size
            allConfirmed = confirmed
            // 当天新错题：已确认、尚未进入复习阶段（无复习记录或 stage == 0）。
            fresh = confirmed.filter { q ->
                val s = repo.getReviewState(q.id)
                s == null || s.stage == 0
            }
            mastered = confirmed.count { q ->
                repo.getReviewState(q.id)?.stage == 4
            }
        }
        loaded = true
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = EhPagePadding),
    ) {
        ScreenTitle("复习")
        if (!loaded) {
            EhLoadingState("正在加载今日复习…")
            return@Column
        }

        EhSectionTitle("今日任务")
        Spacer(Modifier.height(8.dp))
        if (due.isEmpty()) {
            EhCard { Text("今天没有到期的复习题，太棒了！", style = MaterialTheme.typography.bodyLarge) }
        } else {
            EhCard {
                Text("今日待复习 ${due.size} 道", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                due.take(3).forEach { q ->
                    OutlinedButton(
                        onClick = { navController.navigate(Routes.review(q.id)) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("第 ${q.displayNo} 题：${q.stemText.take(30)}") }
                    Spacer(Modifier.height(8.dp))
                }
                if (due.size > 3) {
                    Text("还有 ${due.size - 3} 道，去学生模式继续复习。", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        EhSectionTitle("当天新错题订正")
        Spacer(Modifier.height(8.dp))
        if (fresh.isEmpty()) {
            EhCard { Text("没有待订正的新错题。", style = MaterialTheme.typography.bodyLarge) }
        } else {
            fresh.forEach { q ->
                EhCard(onClick = { navController.navigate(Routes.review(q.id)) }) {
                    Text("第 ${q.displayNo} 题", style = MaterialTheme.typography.titleMedium)
                    Text(q.stemText.take(60), style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        Spacer(Modifier.height(16.dp))
        EhSectionTitle("自由练习")
        Spacer(Modifier.height(8.dp))
        EhCard {
            Text("从全部已确认错题中挑一道练一练。", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    val target = allConfirmed.filter { q -> q.id !in due.map { it.id } }.randomOrNull()
                        ?: allConfirmed.randomOrNull()
                    if (target != null) navController.navigate(Routes.review(target.id))
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = allConfirmed.isNotEmpty(),
            ) { Text("随机练一道") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { navController.navigate(Routes.LIBRARY) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("去错题库自选") }
        }

        Spacer(Modifier.height(16.dp))
        EhSectionTitle("学习进步")
        Spacer(Modifier.height(8.dp))
        EhCard {
            Text("已确认错题：$totalConfirmed 道", style = MaterialTheme.typography.bodyLarge)
            Text("已掌握（完成全部复测阶段）：$mastered 道", style = MaterialTheme.typography.bodyLarge, color = EhColors.Correct)
            Text("今日待复习：${due.size} 道", style = MaterialTheme.typography.bodyLarge)
            if (totalConfirmed == 0) {
                Spacer(Modifier.height(8.dp))
                EhEmptyState("还没有错题，先去拍一道吧。", "拍照录题") { navController.navigate(Routes.CAPTURE) }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
