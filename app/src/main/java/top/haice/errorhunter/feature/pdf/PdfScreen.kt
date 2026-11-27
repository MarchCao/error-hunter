package top.haice.errorhunter.feature.pdf

import android.content.Intent
import android.print.PrintManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import top.haice.errorhunter.data.local.QuestionEntity
import top.haice.errorhunter.platform.PdfExporter
import top.haice.errorhunter.platform.PdfPrintAdapter
import top.haice.errorhunter.platform.PdfQuestionSnapshot
import top.haice.errorhunter.ui.LocalContainer
import java.io.File
import kotlinx.coroutines.flow.first

/** S07 PDF 导出：本周待复习 / 未掌握 / 手选；学生版 / 家长版；保存、分享、系统打印。 */
@Composable
fun PdfScreen(navController: NavController) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    var questions by remember { mutableStateOf<List<QuestionEntity>>(emptyList()) }
    var childId by remember { mutableStateOf<String?>(null) }
    var scopeSel by remember { mutableStateOf("due") } // due / unmastered / all
    var edition by remember { mutableStateOf(PdfExporter.Edition.STUDENT) }
    var hideNodes by remember { mutableStateOf(false) }
    var showTextbookRef by remember { mutableStateOf(false) }
    val picked = remember { mutableStateMapOf<String, Boolean>() }
    var status by remember { mutableStateOf<String?>(null) }
    var pdfFile by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val child = repo.getFirstChild()
        childId = child?.id
        if (child != null) {
            questions = repo.observeConfirmed(child.id).first()
        }
    }
    val today = repo.today()
    val weekEnd = today.plusDays((7 - today.dayOfWeek.value).toLong())
    val scoped = when (scopeSel) {
        "due" -> questions.filter { q ->
            // 本周到期：今天至本周日并含逾期（需查 review_state；此处用简化：全部未掌握题按需筛选在生成时完成）
            true
        }
        "unmastered" -> questions
        else -> questions
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && pdfFile != null) {
            scope.launch {
                runCatching {
                    container.appContext.contentResolver.openOutputStream(uri)?.use { out ->
                        pdfFile!!.inputStream().use { it.copyTo(out) }
                    }
                }.onSuccess { status = "已保存到所选位置。" }
                    .onFailure { status = "保存失败：${it.message}" }
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text("导出 PDF 练习卷")
        Text("A4 黑白练习卷。学生版不含答案；家长版题号与学生版完全对应。", modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(12.dp))
        Text("范围：")
        Row { OutlinedButton(onClick = { scopeSel = "due" }) { Text(if (scopeSel == "due") "● 本周待复习" else "本周待复习") } }
        Row { OutlinedButton(onClick = { scopeSel = "unmastered" }) { Text(if (scopeSel == "unmastered") "● 未掌握" else "未掌握") } }
        Row { OutlinedButton(onClick = { scopeSel = "all" }) { Text(if (scopeSel == "all") "● 全部已确认" else "全部已确认") } }
        Spacer(Modifier.height(8.dp))
        Text("版本：")
        Row {
            OutlinedButton(onClick = { edition = PdfExporter.Edition.STUDENT }) { Text(if (edition == PdfExporter.Edition.STUDENT) "● 学生版" else "学生版") }
            OutlinedButton(onClick = { edition = PdfExporter.Edition.PARENT }) { Text(if (edition == PdfExporter.Edition.PARENT) "● 家长版" else "家长版") }
        }
        if (edition == PdfExporter.Edition.STUDENT) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = hideNodes, onCheckedChange = { hideNodes = it })
                Text("隐藏知识点名称（减少提示）")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = showTextbookRef, onCheckedChange = { showTextbookRef = it })
                Text("在学生版显示教材章节名（默认不显示）")
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("选题（${scoped.size} 题，默认全选）：")
        scoped.forEach { q ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = picked[q.id] ?: true, onCheckedChange = { picked[q.id] = it })
                Text("第 ${q.displayNo} 题：${q.stemText.take(24)}")
            }
        }
        status?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(12.dp))
        Button(
            enabled = !busy && scoped.isNotEmpty(),
            onClick = {
                val cid = childId ?: return@Button
                busy = true
                scope.launch {
                    val chosen = scoped.filter { picked[it.id] != false }
                    // 本周待复习 / 未掌握：按 review_state 过滤
                    val filtered = when (scopeSel) {
                        "due" -> chosen.filter { q ->
                            val s = repo.getReviewState(q.id)
                            s != null && s.status == "DUE" && s.nextReviewDate != null && s.nextReviewDate <= weekEnd.toString()
                        }
                        "unmastered" -> chosen.filter { q ->
                            val s = repo.getReviewState(q.id)
                            s != null && s.status == "DUE"
                        }
                        else -> chosen
                    }
                    if (filtered.isEmpty()) { status = "所选范围内没有题目。"; busy = false; return@launch }
                    val nodesById = repo.observeNodes("math-g5-v1").first().associateBy { it.id }
                    val snapshots = filtered.map { q ->
                        val summary = repo.getErrorSummary(q.id)
                        val steps = runCatching {
                            Json.decodeFromString<List<String>>(q.solutionStepsJson)
                        }.getOrDefault(emptyList())
                        val textbookRef = q.primaryNodeId?.let { nid ->
                            repo.getTextbookJumps(nid).joinToString("；") { j ->
                                "${j.textbookTitle}${j.chapterTitle?.let { "·$it" } ?: ""}·第 ${j.startPrintedPage} 页"
                            }.ifBlank { null }
                        }
                        PdfQuestionSnapshot(q.displayNo, q.stemText, q.correctAnswer, steps,
                            summary?.errorType ?: "UNKNOWN", summary?.observedError, summary?.correctAction,
                            q.primaryNodeId?.let { nodesById[it]?.name } ?: "未分类", q.cleanImagePath, textbookRef)
                    }.sortedWith(compareBy({ it.nodeName }, { it.displayNo }))
                    val batch = repo.createBatch(cid, filtered.map { it.id },
                        Json.encodeToString(mapOf("scope" to scopeSel, "edition" to edition.name)))
                    val file = container.pdfExporter.export(batch.batchNo, edition, snapshots, hideNodes, showTextbookRef)
                    pdfFile = file
                    repo.setBatchPdfPaths(batch.id,
                        if (edition == PdfExporter.Edition.STUDENT) "pdf/${file.name}" else null,
                        if (edition == PdfExporter.Edition.PARENT) "pdf/${file.name}" else null)
                    status = "已生成：批次 ${batch.batchNo}，${filtered.size} 题，${if (edition == PdfExporter.Edition.STUDENT) "学生版" else "家长版"}。"
                    busy = false
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "生成中…" else "生成 PDF") }
        pdfFile?.let { file ->
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { saveLauncher.launch(file.name) }, Modifier.fillMaxWidth()) { Text("保存到文件（选择位置）") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                val uri = FileProvider.getUriForFile(container.appContext, "${container.appContext.packageName}.fileprovider", file)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                container.appContext.startActivity(Intent.createChooser(intent, "分享 PDF").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }, Modifier.fillMaxWidth()) { Text("分享 PDF") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                val pm = container.appContext.getSystemService(android.content.Context.PRINT_SERVICE) as PrintManager
                pm.print("错题猎人-${file.name}", PdfPrintAdapter(container.appContext, file), null)
                status = "已发起打印（系统打印对话框）。是否实际出纸以打印机为准。"
            }, Modifier.fillMaxWidth()) { Text("系统打印") }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { navController.popBackStack() }, Modifier.fillMaxWidth()) { Text("返回") }
    }
}
