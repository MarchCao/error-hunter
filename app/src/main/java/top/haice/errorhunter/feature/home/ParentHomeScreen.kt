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
import top.haice.errorhunter.data.local.ChildEntity
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.Routes
import kotlinx.coroutines.flow.first

/** S02 家长首页：拍照录题（主按钮）、待确认草稿、待复习数、知识树/错题库、PDF 打印、纸质批改登记、设置、进入学生模式。 */
@Composable
fun ParentHomeScreen(
    navController: NavController,
    parentUnlocked: Boolean,
    onRequestUnlock: () -> Unit,
    onEnterStudentMode: () -> Unit,
) {
    val container = LocalContainer.current
    val repo = container.repository
    var child by remember { mutableStateOf<ChildEntity?>(null) }
    var draftCount by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        child = repo.getFirstChild()
        child?.let { c ->
            draftCount = repo.observeQuestions(c.id).let {
                var n = 0
                // 一次性读取：Flow 首值
                it.first().count { q -> q.status != "CONFIRMED" }
            }
        }
    }
    var dueCount by remember { mutableStateOf(0) }
    LaunchedEffect(child?.id) {
        child?.let { c ->
            repo.observeDueCount(c.id).collect { dueCount = it }
        }
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text("家长首页")
        Spacer(Modifier.height(4.dp))
        Text(child?.let { "孩子：${it.nickname} · 五年级数学" } ?: "正在加载…")
        if (!parentUnlocked) {
            Spacer(Modifier.height(12.dp))
            Text("进程重启后首次进入家长功能需要验证 PIN。")
            Button(onClick = onRequestUnlock, modifier = Modifier.fillMaxWidth()) { Text("验证家长 PIN") }
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { navController.navigate(Routes.CAPTURE) },
            modifier = Modifier.fillMaxWidth(),
            enabled = parentUnlocked,
        ) { Text("拍照录题") }
        Spacer(Modifier.height(8.dp))
        Text("待确认草稿：$draftCount　题")
        Text("今日待复习：$dueCount　题")
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { navController.navigate(Routes.LIBRARY) }, Modifier.fillMaxWidth(), enabled = parentUnlocked) { Text("知识树 / 错题库") }
        OutlinedButton(onClick = { navController.navigate(Routes.PDF) }, Modifier.fillMaxWidth(), enabled = parentUnlocked) { Text("PDF 打印 / 导出") }
        OutlinedButton(onClick = { navController.navigate(Routes.BATCHES) }, Modifier.fillMaxWidth(), enabled = parentUnlocked) { Text("纸质批改登记") }
        OutlinedButton(onClick = { navController.navigate(Routes.SETTINGS) }, Modifier.fillMaxWidth(), enabled = parentUnlocked) { Text("设置与备份") }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = onEnterStudentMode, Modifier.fillMaxWidth()) { Text("进入学生模式") }
        Spacer(Modifier.height(8.dp))
        Text("提示：家长进入学生模式无需 PIN；学生返回家长模式需 PIN。")
    }
}
