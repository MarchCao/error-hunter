package top.haice.errorhunter.feature.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.Routes

/** S06 学生首页：今日最多 3 道；先只显示干净题面；无题显示空状态。 */
@Composable
fun StudentHomeScreen(navController: NavController, onExitStudentMode: () -> Unit) {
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
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text("你好，$nickname")
        Spacer(Modifier.height(8.dp))
        if (!loaded) {
            Text("正在加载今日复习…")
        } else if (queue.isEmpty()) {
            Text("今天没有要复习的题，太棒了！")
            Text("如果明天有新题出现，这里会显示出来。")
        } else {
            Text("今日待复习（${queue.size} 道）：")
            Spacer(Modifier.height(8.dp))
            queue.forEach { q ->
                OutlinedButton(
                    onClick = { navController.navigate(Routes.review(q.id)) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("第 ${q.displayNo} 题：${q.stemText.take(30)}") }
                Spacer(Modifier.height(8.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = onExitStudentMode, modifier = Modifier.fillMaxWidth()) { Text("退出学生模式（需家长 PIN）") }
    }
}
