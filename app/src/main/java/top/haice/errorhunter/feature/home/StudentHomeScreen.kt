package top.haice.errorhunter.feature.home

import androidx.activity.compose.BackHandler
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
import top.haice.errorhunter.data.local.QuestionEntity
import top.haice.errorhunter.ui.EhCard
import top.haice.errorhunter.ui.EhEmptyState
import top.haice.errorhunter.ui.EhLoadingState
import top.haice.errorhunter.ui.EhPagePadding
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.Routes
import top.haice.errorhunter.ui.ScreenTitle
import top.haice.errorhunter.ui.theme.EhColors

/** V0.2 学生首页：今日最多 3 道；先只显示干净题面；无题显示空状态。 */
@Composable
fun StudentHomeScreen(navController: NavController, onExitStudentMode: () -> Unit) {
    // 返回键不直接回家长首页：走同一退出路径（PIN 开启时弹验证，错 PIN/
    // 取消都留在学生模式）。只在学生首页生效，学生复习页内返回仍正常。
    BackHandler { onExitStudentMode() }
    val container = LocalContainer.current
    val repo = container.repository
    var queue by remember { mutableStateOf<List<QuestionEntity>>(emptyList()) }
    var nickname by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val child = repo.getFirstChild()
        if (child != null) {
            nickname = child.nickname
            queue = repo.todayQueue(child.id)
        }
        loaded = true
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = EhPagePadding),
    ) {
        ScreenTitle("你好，$nickname")
        if (!loaded) {
            EhLoadingState("正在加载今日复习…")
            return@Column
        }
        if (queue.isEmpty()) {
            EhCard {
                EhEmptyState("今天没有要复习的题，太棒了！")
                Text(
                    "如果明天有新题出现，这里会显示出来。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EhColors.TextSecondary,
                )
            }
        } else {
            Text("今日待复习（${queue.size} 道）：", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            queue.forEach { q ->
                EhCard(onClick = { navController.navigate(Routes.review(q.id)) }) {
                    Text("第 ${q.displayNo} 题", style = MaterialTheme.typography.titleMedium)
                    Text(q.stemText.take(60), style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = onExitStudentMode, modifier = Modifier.fillMaxWidth()) {
            Text("退出学生模式（家长验证，仅在开启儿童保护时需要 PIN）")
        }
        Spacer(Modifier.height(16.dp))
    }
}
