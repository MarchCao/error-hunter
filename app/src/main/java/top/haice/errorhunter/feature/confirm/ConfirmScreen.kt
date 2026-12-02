package top.haice.errorhunter.feature.confirm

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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import top.haice.errorhunter.ai.Analysis
import top.haice.errorhunter.ai.ErrorTypes
import top.haice.errorhunter.data.local.KnowledgeNodeEntity
import top.haice.errorhunter.data.local.QuestionEntity
import top.haice.errorhunter.ui.EhCard
import top.haice.errorhunter.ui.EhErrorState
import top.haice.errorhunter.ui.EhLoadingState
import top.haice.errorhunter.ui.EhPagePadding
import top.haice.errorhunter.ui.EhSectionTitle
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.ScreenTitle

/** S04 分析确认：对照原图编辑题干、原作答、答案、错点、知识点；可暂存草稿。 */
@Composable
fun ConfirmScreen(navController: NavController, questionId: String) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    var question by remember { mutableStateOf<QuestionEntity?>(null) }
    var leaves by remember { mutableStateOf<List<KnowledgeNodeEntity>>(emptyList()) }
    var stem by remember { mutableStateOf("") }
    var originalAnswer by remember { mutableStateOf("") }
    var originalWork by remember { mutableStateOf("") }
    var correctAnswer by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf("") }
    var errorType by remember { mutableStateOf(ErrorTypes.UNKNOWN) }
    var nodeId by remember { mutableStateOf<String?>(null) }
    var observedError by remember { mutableStateOf("") }
    var correctAction by remember { mutableStateOf("") }
    var tip by remember { mutableStateOf("") }
    var summaryWhere by remember { mutableStateOf("") }
    var summaryWhy by remember { mutableStateOf("") }
    var summaryNext by remember { mutableStateOf("") }
    var confidence by remember { mutableStateOf<Float?>(null) }
    var analysis by remember { mutableStateOf<Analysis?>(null) }
    var analysisSource by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var nodeMenu by remember { mutableStateOf(false) }
    var typeMenu by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    // V0.2：默认以可读卡片展示分析结果，仅点击“编辑”时显示表单。
    var editing by remember { mutableStateOf(false) }
    // 待返回：与 CaptureScreen 同理，Room 写完后的 popBackStack() 不直接放在
    // 协程恢复点上，改为状态驱动，由组合副作用发起（见下 LaunchedEffect）。
    var pendingPop by remember { mutableStateOf(false) }

    // 导航根因同 CaptureScreen（run 46203883348）：确认/暂存的 Room 事务提交后，
    // 只置 pendingPop，由副作用阶段执行 popBackStack()。
    LaunchedEffect(pendingPop) {
        if (!pendingPop) return@LaunchedEffect
        pendingPop = false
        navController.popBackStack()
    }

    LaunchedEffect(questionId) {
        val q = repo.getQuestion(questionId)
        question = q
        leaves = repo.getLeafNodes("math-g5-v1")
        // V0.2：分析结果按 question_id 从 Room 读（analysis_result 表），进程重启仍可恢复；
        // 不再读 AppContainer.lastAnalysis 全局临时变量（已删除）。
        val a: Analysis? = repo.getAnalysisResult(questionId)
        analysis = a
        analysisSource = repo.getAnalysisSource(questionId)
        if (q != null) {
            stem = q.stemText
            correctAnswer = q.correctAnswer ?: ""
            nodeId = q.primaryNodeId
        }
        if (a != null) {
            if (stem.isBlank()) stem = a.stemText
            originalAnswer = a.originalAnswer ?: ""
            originalWork = a.originalWork ?: ""
            if (correctAnswer.isBlank()) correctAnswer = a.correctAnswer ?: ""
            steps = a.solutionSteps.joinToString("\n")
            errorType = a.errorType
            if (nodeId == null) nodeId = a.primaryNodeId
            observedError = a.observedError ?: ""
            correctAction = a.correctAction ?: ""
            tip = a.tip ?: ""
            summaryWhere = a.studentSummary.where ?: ""
            summaryWhy = a.studentSummary.why ?: ""
            summaryNext = a.studentSummary.next ?: ""
            confidence = a.confidence
        }
        loaded = true
    }

    if (!loaded) {
        EhLoadingState("正在加载分析结果…")
        return
    }
    val q = question
    if (q == null) {
        EhErrorState("题目不存在。") { navController.popBackStack() }
        return
    }
    val nodeName = leaves.firstOrNull { it.id == nodeId }?.name ?: "未选择"
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = EhPagePadding),
    ) {
        ScreenTitle("确认错题（第 ${q.displayNo} 题）")
        if (analysisSource == "mock") {
            Spacer(Modifier.height(8.dp))
            Text("模拟数据：本次分析未调用真实千问，仅用于测试流程；可删除后重新用真实 AI 分析。")
        }
        confidence?.let {
            Spacer(Modifier.height(8.dp))
            Text(if (it < 0.75f) "AI 置信度 ${(it * 100).toInt()}%：较低，请仔细核对。" else "AI 置信度 ${(it * 100).toInt()}%。任何置信度都需家长确认。")
        }
        Spacer(Modifier.height(12.dp))
        if (!editing) {
            // 可读卡片：识别结果、正确答案、知识点、错点总结。
            EhCard {
                EhSectionTitle("识别结果")
                Spacer(Modifier.height(8.dp))
                Text(stem.ifBlank { "（未识别出题干）" }, style = MaterialTheme.typography.bodyLarge)
                if (originalAnswer.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("孩子原答案：$originalAnswer", style = MaterialTheme.typography.bodyMedium)
                }
                if (originalWork.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("原作答过程：$originalWork", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(12.dp))
            EhCard {
                EhSectionTitle("正确答案")
                Spacer(Modifier.height(8.dp))
                Text(correctAnswer.ifBlank { "（待填写）" }, style = MaterialTheme.typography.bodyLarge)
                if (steps.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(steps, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(12.dp))
            EhCard {
                EhSectionTitle("知识点与错点")
                Spacer(Modifier.height(8.dp))
                Text("知识点：$nodeName", style = MaterialTheme.typography.bodyMedium)
                Text("错点类型：${ErrorTypes.LABELS[errorType]}", style = MaterialTheme.typography.bodyMedium)
                if (observedError.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("观察到的错误：$observedError", style = MaterialTheme.typography.bodyMedium)
                }
                if (correctAction.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("下次注意：$correctAction", style = MaterialTheme.typography.bodyMedium)
                }
                if (tip.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("提示：$tip", style = MaterialTheme.typography.bodyMedium)
                }
                if (summaryWhere.isNotBlank() || summaryWhy.isNotBlank() || summaryNext.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text("错在哪：${summaryWhere.ifBlank { "—" }}", style = MaterialTheme.typography.bodyMedium)
                    Text("为什么错：${summaryWhy.ifBlank { "—" }}", style = MaterialTheme.typography.bodyMedium)
                    Text("下次怎么做：${summaryNext.ifBlank { "—" }}", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { editing = true }, Modifier.fillMaxWidth()) { Text("编辑分析结果") }
            Spacer(Modifier.height(12.dp))
        }
        if (editing) {
        OutlinedTextField(value = stem, onValueChange = { stem = it }, label = { Text("题干") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = originalAnswer, onValueChange = { originalAnswer = it }, label = { Text("原作答（孩子写的答案）") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = originalWork, onValueChange = { originalWork = it }, label = { Text("原作答过程（可空）") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = correctAnswer, onValueChange = { correctAnswer = it }, label = { Text("正确答案") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = steps, onValueChange = { steps = it }, label = { Text("解题步骤（每行一条）") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { nodeMenu = true }, Modifier.fillMaxWidth()) { Text("知识点：$nodeName") }
        DropdownMenu(expanded = nodeMenu, onDismissRequest = { nodeMenu = false }) {
            leaves.forEach { n ->
                DropdownMenuItem(text = { Text(n.name) }, onClick = { nodeId = n.id; nodeMenu = false })
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { typeMenu = true }, Modifier.fillMaxWidth()) { Text("错点类型：${ErrorTypes.LABELS[errorType]}") }
        DropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
            ErrorTypes.ALL.forEach { t ->
                DropdownMenuItem(text = { Text(ErrorTypes.LABELS[t] ?: t) }, onClick = { errorType = t; typeMenu = false })
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = observedError, onValueChange = { observedError = it }, label = { Text("观察到的错误") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = correctAction, onValueChange = { correctAction = it }, label = { Text("下次可执行的动作") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = tip, onValueChange = { tip = it }, label = { Text("短提示（≤30 字）") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = summaryWhere, onValueChange = { summaryWhere = it }, label = { Text("错在哪（≤30 字）") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = summaryWhy, onValueChange = { summaryWhy = it }, label = { Text("为什么错（≤30 字）") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = summaryNext, onValueChange = { summaryNext = it }, label = { Text("下次怎么做（≤30 字）") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { editing = false }, Modifier.fillMaxWidth()) { Text("完成编辑（返回卡片查看）") }
        }
        error?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(16.dp))
        Button(onClick = {
            when {
                stem.isBlank() -> error = "题干不能为空"
                correctAnswer.isBlank() -> error = "正确答案未确认：请填写正确答案后才能确认"
                nodeId == null -> error = "请先选择知识点（没有合适的可先保存草稿）"
                (analysis?.needsCleanImage == true && q.cleanImagePath == null) -> error = "干净题面未就绪：几何题/含批注的题需先准备干净题图"
                tip.length > 30 -> error = "短提示超过 30 字"
                listOf(summaryWhere, summaryWhy, summaryNext).any { it.length > 30 } -> error = "错点卡子项超过 30 字"
                else -> {
                    scope.launch {
                        val analysis = Analysis(
                            stemText = stem, answerType = q.answerType, needsCleanImage = false,
                            originalAnswer = originalAnswer.ifBlank { null },
                            originalWork = originalWork.ifBlank { null },
                            correctAnswer = correctAnswer,
                            solutionSteps = steps.lines().filter { it.isNotBlank() },
                            knowledgeCandidates = listOfNotNull(nodeId), primaryNodeId = nodeId,
                            errorType = errorType, evidenceStatus = "OBSERVED",
                            observedError = observedError.ifBlank { null },
                            correctAction = correctAction.ifBlank { null },
                            tip = tip.ifBlank { null },
                            studentSummary = top.haice.errorhunter.ai.StudentSummary(
                                summaryWhere.ifBlank { null }, summaryWhy.ifBlank { null }, summaryNext.ifBlank { null },
                            ),
                            confidence = confidence,
                        )
                        repo.confirmQuestion(q.id, stem, q.answerType, correctAnswer,
                            steps.lines().filter { it.isNotBlank() }, nodeId, analysis, q.cleanImagePath)
                        pendingPop = true
                    }
                }
            }
        }, Modifier.fillMaxWidth()) { Text("确认并加入错题库") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = {
            scope.launch {
                repo.updateDraft(q.id) {
                    it.copy(stemText = stem, correctAnswer = correctAnswer.ifBlank { null },
                        primaryNodeId = nodeId, status = "DRAFT")
                }
                pendingPop = true
            }
        }, Modifier.fillMaxWidth()) { Text("暂存草稿") }
    }
}
