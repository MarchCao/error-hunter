package top.haice.errorhunter.feature.capture

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import top.haice.errorhunter.ai.AnalyzeImage
import top.haice.errorhunter.ai.AnalyzeRequest
import top.haice.errorhunter.ai.CandidateNode
import top.haice.errorhunter.platform.FileStore
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.Routes
import top.haice.errorhunter.ui.toImageBitmap
import java.io.File
import java.util.UUID

/** S03 拍照与裁剪：系统相机 / 相册、旋转/裁剪/脱敏副本预览；明确点击“发送给千问分析”才上传。 */
@Composable
fun CaptureScreen(navController: NavController) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("请选择拍照或从相册选择。") }
    var processed by remember { mutableStateOf<FileStore.ProcessedImage?>(null) }
    var bitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    // 裁剪框（归一化 0..1），拖动绘制；null = 全图
    var cropStart by remember { mutableStateOf<Offset?>(null) }
    var cropEnd by remember { mutableStateOf<Offset?>(null) }
    var analyzing by remember { mutableStateOf(false) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }

    fun loadPreview(p: FileStore.ProcessedImage) {
        processed = p
        bitmap = container.fileStore.resolve(p.relativePath).toImageBitmap()
        cropStart = null; cropEnd = null
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) {
            val uri = cameraUri
            if (uri != null) {
                scope.launch {
                    runCatching { container.fileStore.importImage(uri, "orig-${UUID.randomUUID()}.jpg") }
                        .onSuccess { loadPreview(it); status = "已导入脱敏副本（已清除 EXIF）。拖动图片可框选裁剪范围。" }
                        .onFailure { status = "导入失败：${it.message}" }
                }
            }
        } else status = "已取消拍照。"
    }
    val pickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { container.fileStore.importImage(uri, "orig-${UUID.randomUUID()}.jpg") }
                    .onSuccess { loadPreview(it); status = "已导入脱敏副本（已清除 EXIF）。拖动图片可框选裁剪范围。" }
                    .onFailure { status = "导入失败：${it.message}" }
            }
        } else status = "已取消选择。"
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text("拍照 / 导入错题")
        Spacer(Modifier.height(8.dp))
        Text("提示：请检查题图是否含正确答案、错误作答或老师批注；若无法清理，则只使用手工确认的题干。几何题不可缺失干净题图。")
        Spacer(Modifier.height(12.dp))
        Button(onClick = {
            val file = File(container.appContext.cacheDir, "camera-${UUID.randomUUID()}.jpg")
            val uri = FileProvider.getUriForFile(container.appContext, "${container.appContext.packageName}.fileprovider", file)
            cameraUri = uri
            cameraLauncher.launch(uri)
        }, Modifier.fillMaxWidth()) { Text("拍照") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { pickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("从相册选择") }
        Spacer(Modifier.height(12.dp))
        Text(status)
        bitmap?.let { bmp ->
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxWidth()
                    .onSizeChanged { viewSize = it }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { cropStart = it; cropEnd = it },
                            onDragEnd = {},
                            onDrag = { change, _ -> cropEnd = change.position },
                        )
                    },
            ) {
                Image(bmp, contentDescription = "题目预览", modifier = Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                Canvas(Modifier.matchParentSize()) {
                    val s = cropStart; val e = cropEnd
                    if (s != null && e != null) {
                        val left = minOf(s.x, e.x); val top = minOf(s.y, e.y)
                        val right = maxOf(s.x, e.x); val bottom = maxOf(s.y, e.y)
                        val shade = Color(0x88000000.toInt())
                        drawRect(shade, Offset(0f, 0f), Size(size.width, top))
                        drawRect(shade, Offset(0f, bottom), Size(size.width, size.height - bottom))
                        drawRect(shade, Offset(0f, top), Size(left, bottom - top))
                        drawRect(shade, Offset(right, top), Size(size.width - right, bottom - top))
                        drawRect(Color.Red, Offset(left, top), Size(right - left, bottom - top), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                val p = processed ?: return@OutlinedButton
                scope.launch {
                    runCatching { container.fileStore.rotateImage(p.relativePath, "orig-${UUID.randomUUID()}.jpg", 90f) }
                        .onSuccess { loadPreview(it); status = "已旋转 90°。" }
                        .onFailure { status = "旋转失败：${it.message}" }
                }
            }, Modifier.fillMaxWidth()) { Text("旋转 90°") }
            OutlinedButton(onClick = {
                val p = processed ?: return@OutlinedButton
                val s = cropStart; val e = cropEnd
                if (s == null || e == null || viewSize.width == 0) { status = "请先在图片上拖动框选裁剪范围（或直接使用全图）。"; return@OutlinedButton }
                val rect = FileStore.CropRect(
                    minOf(s.x, e.x) / viewSize.width, minOf(s.y, e.y) / viewSize.height,
                    maxOf(s.x, e.x) / viewSize.width, maxOf(s.y, e.y) / viewSize.height,
                )
                scope.launch {
                    runCatching { container.fileStore.cropImage(p.relativePath, "crop-${UUID.randomUUID()}.jpg", rect) }
                        .onSuccess { loadPreview(it); status = "已裁剪。" }
                        .onFailure { status = "裁剪失败：${it.message}" }
                }
            }, Modifier.fillMaxWidth()) { Text("按框选裁剪") }
            Spacer(Modifier.height(12.dp))
            Button(
                enabled = !analyzing,
                onClick = {
                    val p = processed ?: return@Button
                    analyzing = true
                    scope.launch {
                        val child = repo.getFirstChild()
                        if (child == null) { status = "请先完成初次配置。"; analyzing = false; return@launch }
                        // 预算预检（仅真实代理调用；Mock 不计费）：超限阻止新分析，手工录入仍可用
                        val usingProxy = container.aiSettings.proxyUrl()?.isNotBlank() == true
                        if (usingProxy && repo.monthCostSoFar() >= top.haice.errorhunter.platform.AiSettingsStore.MONTHLY_BUDGET_CNY) {
                            status = "本月 AI 预算已用完（10 元），本次不发送分析。可改用手动录入。"
                            analyzing = false
                            return@launch
                        }
                        // 草稿状态机：先建 DRAFT → ANALYZING；成功后 NEED_CONFIRM，失败/取消回 DRAFT
                        val draft0 = repo.createDraft(
                            childId = child.id, stemText = "",
                            answerType = "UNKNOWN", correctAnswer = null,
                            primaryNodeId = null,
                            imagePaths = listOf(p.relativePath), imageHashes = listOf(p.sha256),
                            originalAnswer = null, originalWork = null,
                        )
                        repo.setQuestionStatus(draft0.id, "ANALYZING")
                        // 判重：同图 SHA-256
                        repo.findDuplicateByImage(child.id, p.sha256)?.let { old ->
                            status = "疑似重复：第 ${old.displayNo} 题已存在相同图片（${old.stemText.take(20)}）。可继续新建，或去错题库查看旧题。"
                        }
                        val bytes = container.fileStore.resolve(p.relativePath).readBytes()
                        val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                        val leaves = repo.getLeafNodes("math-g5-v1")
                        val req = AnalyzeRequest(
                            requestId = UUID.randomUUID().toString(),
                            knowledgeTreeVersion = "math-g5-v1",
                            images = listOf(AnalyzeImage("original", "image/jpeg", b64)),
                            candidateNodes = leaves.map { CandidateNode(it.id, it.name) },
                        )
                        val result = container.analyzer().analyze(req)
                        result.onSuccess { resp ->
                            container.lastAnalysis = resp.analysis
                            repo.updateDraft(draft0.id) {
                                it.copy(stemText = resp.analysis.stemText,
                                    answerType = resp.analysis.answerType,
                                    correctAnswer = resp.analysis.correctAnswer,
                                    primaryNodeId = resp.analysis.primaryNodeId)
                            }
                            repo.updateAttemptEvidence(draft0.id, resp.analysis.originalAnswer, resp.analysis.originalWork)
                            repo.setQuestionStatus(draft0.id, "NEED_CONFIRM")
                            repo.recordUsage(resp.requestId, resp.model, "OK", resp.usage.inputTokens, resp.usage.outputTokens, resp.usage.estimatedCostCny)
                            analyzing = false
                            navController.navigate(Routes.confirm(draft0.id))
                        }.onFailure { e ->
                            repo.setQuestionStatus(draft0.id, "DRAFT")
                            status = "分析失败：${e.message}。草稿已保留，可改用手动录入。"
                            analyzing = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (analyzing) "分析中…" else "发送给千问分析") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                val p = processed
                scope.launch {
                    val child = repo.getFirstChild() ?: return@launch
                    val draft = repo.createDraft(
                        childId = child.id, stemText = "", answerType = "UNKNOWN", correctAnswer = null,
                        primaryNodeId = null,
                        imagePaths = p?.let { listOf(it.relativePath) } ?: emptyList(),
                        imageHashes = p?.let { listOf(it.sha256) } ?: emptyList(),
                        originalAnswer = null, originalWork = null,
                    )
                    container.lastAnalysis = null
                    navController.navigate(Routes.confirm(draft.id))
                }
            }, Modifier.fillMaxWidth()) { Text("手动录入（不联网）") }
            Text("未点击“发送给千问分析”前，图片不会上传。", modifier = Modifier.padding(top = 8.dp))
        }
    }
}
