package top.haice.errorhunter.feature.batch

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import top.haice.errorhunter.data.local.PrintBatchEntity
import top.haice.errorhunter.data.local.PrintBatchItemEntity
import top.haice.errorhunter.domain.ReviewEngine
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.Routes
import java.util.UUID

/** S08 纸质练习登记：批次列表。 */
@Composable
fun BatchListScreen(navController: NavController) {
    val container = LocalContainer.current
    val repo = container.repository
    var childId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { childId = repo.getFirstChild()?.id }
    val batchesFlow = remember(childId) { childId?.let { repo.observeBatches(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList()) }
    val batches by batchesFlow.collectAsState(emptyList())
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text("纸质批改登记")
        Text("先在“PDF 打印 / 导出”生成练习卷并打印，再按题号登记结果。", modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(12.dp))
        if (batches.isEmpty()) {
            Text("暂无打印批次。")
        } else {
            batches.forEach { b ->
                OutlinedButton(
                    onClick = { navController.navigate(Routes.batch(b.id)) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("批次 ${b.batchNo}（${b.status}）") }
                Spacer(Modifier.height(6.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { navController.popBackStack() }, Modifier.fillMaxWidth()) { Text("返回") }
    }
}

/** S08 批次详情：逐题选择结果；未做可跳过；批量保存；同一事件只生效一次。 */
@Composable
fun BatchDetailScreen(navController: NavController, batchId: String) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    var batch by remember { mutableStateOf<PrintBatchEntity?>(null) }
    var items by remember { mutableStateOf<List<PrintBatchItemEntity>>(emptyList()) }
    var stems by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val results = remember { mutableStateMapOf<String, ReviewEngine.ReviewResult?>() }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(batchId) {
        batch = repo.getBatch(batchId)
        val list = repo.getBatchItems(batchId)
        items = list
        stems = repo.let { r ->
            list.associate { it.questionId to (r.getQuestion(it.questionId)?.stemText ?: "") }
        }
        list.forEach { item ->
            results[item.questionId] = when (item.result) {
                "SOLO_OK" -> ReviewEngine.ReviewResult.SOLO_OK
                "HINT_OK" -> ReviewEngine.ReviewResult.HINT_OK
                "WRONG" -> ReviewEngine.ReviewResult.WRONG
                "UNKNOWN" -> ReviewEngine.ReviewResult.UNKNOWN
                else -> null
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text("批次 ${batch?.batchNo ?: ""} 批改登记")
        Spacer(Modifier.height(12.dp))
        items.forEach { item ->
            val stem = stems[item.questionId] ?: ""
            Text("第 ${item.orderNo} 题：${stem.take(30)}", modifier = Modifier.padding(top = 8.dp))
            if (item.result != null) {
                Text("已登记：${item.result}${if (item.result == "STALE") "（状态已变更，仅记历史）" else ""}")
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    listOf(
                        "独立对" to ReviewEngine.ReviewResult.SOLO_OK,
                        "提示对" to ReviewEngine.ReviewResult.HINT_OK,
                        "错" to ReviewEngine.ReviewResult.WRONG,
                        "不会" to ReviewEngine.ReviewResult.UNKNOWN,
                    ).forEach { (label, r) ->
                        OutlinedButton(onClick = { results[item.questionId] = r }) {
                            Text(if (results[item.questionId] == r) "● $label" else label)
                        }
                    }
                }
            }
        }
        status?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(16.dp))
        Button(
            enabled = !busy,
            onClick = {
                busy = true
                scope.launch {
                    var n = 0
                    items.forEach { item ->
                        val r = results[item.questionId] ?: return@forEach
                        if (item.result != null) return@forEach
                        val applied = repo.recordBatchResult(batchId, item.questionId, r, r == ReviewEngine.ReviewResult.HINT_OK, false, UUID.randomUUID().toString())
                        if (applied) n++
                    }
                    items = repo.getBatchItems(batchId)
                    status = "已保存 $n 题结果。未做的题可跳过，下次再登记。"
                    busy = false
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "保存中…" else "批量保存") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { navController.popBackStack() }, Modifier.fillMaxWidth()) { Text("返回") }
    }
}
