package top.haice.errorhunter.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import top.haice.errorhunter.data.local.ChildEntity
import top.haice.errorhunter.ui.EhCard
import top.haice.errorhunter.ui.EhLoadingState
import top.haice.errorhunter.ui.EhPagePadding
import top.haice.errorhunter.ui.EhSectionTitle
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.Routes
import top.haice.errorhunter.ui.ScreenTitle
import top.haice.errorhunter.ui.theme.EhColors

/**
 * V0.2 家长首页：今日复习、错题统计、拍照/相册/打印/教材快捷入口。
 * 学生模式入口保留在底部（进入学生模式）。
 */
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
    var confirmedCount by remember { mutableStateOf(0) }
    var masteredCount by remember { mutableStateOf(0) }
    var dueCount by remember { mutableStateOf(0) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val c = repo.getFirstChild()
        child = c
        if (c != null) {
            val all = repo.observeQuestions(c.id).first()
            draftCount = all.count { it.status != "CONFIRMED" }
            confirmedCount = all.count { it.status == "CONFIRMED" }
            masteredCount = all.count { q ->
                q.status == "CONFIRMED" && repo.getReviewState(q.id)?.stage == 4
            }
        }
        loaded = true
    }
    LaunchedEffect(child?.id) {
        child?.let { c ->
            repo.observeDueCount(c.id).collect { dueCount = it }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = EhPagePadding),
    ) {
        ScreenTitle("首页")
        Text(
            child?.let { "孩子：${it.nickname} · 五年级数学" } ?: "正在加载…",
            style = MaterialTheme.typography.bodyMedium,
            color = EhColors.TextSecondary,
        )
        if (!parentUnlocked) {
            Spacer(Modifier.height(12.dp))
            EhCard {
                Text("进程重启后首次进入家长功能需要验证 PIN。", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Button(onClick = onRequestUnlock, modifier = Modifier.fillMaxWidth()) { Text("验证家长 PIN") }
            }
        }
        Spacer(Modifier.height(16.dp))

        if (!loaded) {
            EhLoadingState("正在加载…")
            return@Column
        }

        // 今日复习
        EhSectionTitle("今日复习")
        Spacer(Modifier.height(8.dp))
        EhCard(onClick = { navController.navigate(Routes.REVIEW_HOME) }) {
            Text(
                if (dueCount == 0) "今天没有到期的复习题" else "今日待复习：$dueCount 道",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (draftCount > 0) "另有 $draftCount 道草稿待确认。" else "草稿已全部确认。",
                style = MaterialTheme.typography.bodyMedium,
                color = EhColors.TextSecondary,
            )
            Spacer(Modifier.height(8.dp))
            Text("去复习 →", style = MaterialTheme.typography.bodyMedium, color = EhColors.Primary)
        }

        Spacer(Modifier.height(16.dp))
        // 错题统计
        EhSectionTitle("错题统计")
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            EhCard(modifier = Modifier.weight(1f)) {
                Text("$confirmedCount", style = MaterialTheme.typography.headlineMedium)
                Text("已确认错题", style = MaterialTheme.typography.bodySmall)
            }
            EhCard(modifier = Modifier.weight(1f)) {
                Text("$masteredCount", style = MaterialTheme.typography.headlineMedium, color = EhColors.Correct)
                Text("已掌握", style = MaterialTheme.typography.bodySmall)
            }
            EhCard(modifier = Modifier.weight(1f)) {
                Text("$draftCount", style = MaterialTheme.typography.headlineMedium, color = EhColors.AccentAmber)
                Text("待确认草稿", style = MaterialTheme.typography.bodySmall)
            }
        }

        Spacer(Modifier.height(16.dp))
        // 快捷入口
        EhSectionTitle("快捷入口")
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { navController.navigate(Routes.CAPTURE) },
            modifier = Modifier.fillMaxWidth(),
            enabled = parentUnlocked,
        ) { Text("拍照录题") }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { navController.navigate(Routes.CAPTURE) },
                modifier = Modifier.weight(1f),
                enabled = parentUnlocked,
            ) { Text("从相册选图") }
            OutlinedButton(
                onClick = { navController.navigate(Routes.PDF) },
                modifier = Modifier.weight(1f),
                enabled = parentUnlocked,
            ) { Text("打印 / 导出") }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { navController.navigate(Routes.LIBRARY) },
                modifier = Modifier.weight(1f),
                enabled = parentUnlocked,
            ) { Text("错题本") }
            OutlinedButton(
                onClick = { navController.navigate(Routes.TEXTBOOKS) },
                modifier = Modifier.weight(1f),
                enabled = parentUnlocked,
            ) { Text("教材") }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { navController.navigate(Routes.BATCHES) },
            modifier = Modifier.fillMaxWidth(),
            enabled = parentUnlocked,
        ) { Text("纸质批改登记") }

        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = onEnterStudentMode, Modifier.fillMaxWidth()) { Text("进入学生模式") }
        Spacer(Modifier.height(8.dp))
        Text(
            "提示：家长进入学生模式无需 PIN；学生返回家长模式需 PIN（仅在开启儿童保护时）。",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(16.dp))
    }
}
