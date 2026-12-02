package top.haice.errorhunter.feature.capture

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.navigation.NavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.haice.errorhunter.ai.AnalyzeImage
import top.haice.errorhunter.ai.AnalyzeRequest
import top.haice.errorhunter.ai.CandidateNode
import top.haice.errorhunter.ai.mapAnalyzeError
import top.haice.errorhunter.platform.AnalyzerChoice
import top.haice.errorhunter.platform.FileStore
import top.haice.errorhunter.ui.EhCard
import top.haice.errorhunter.ui.EhPagePadding
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.Routes
import top.haice.errorhunter.ui.ScreenTitle
import top.haice.errorhunter.ui.theme.EhColors
import top.haice.errorhunter.ui.toImageBitmap
import java.io.File
import java.util.UUID

/**
 * S03 拍照与裁剪：系统相机 / 相册、旋转/裁剪/增强/遮挡/脱敏副本预览；明确点击“发送给千问分析”才上传。
 *
 * V0.2 P0 修复（拍照闪退根因，代码走查定位；无真机 Logcat，须真机复核）：
 * 1. V0.1 从未在运行时请求 CAMERA 权限：Android 6+ 上无权限调 TakePicture 会抛
 *    SecurityException 闪退。现先检查并请求权限，拒绝时给出去系统设置开启的提示。
 * 2. 相机临时文件 URI 只存在 remember 里：拍照时旋转屏幕/进程重建会丢失，导致回调无图。
 *    现把相机文件路径、已处理图路径、干净题图路径都用 rememberSaveable 保存，恢复后重载预览。
 * 3. file_paths.xml 已含 cache-path（V0.1 已有），FileProvider 配置不变。
 * 4. 分析请求可取消；网络 IO 在 Dispatchers.IO（见 ProxyQwenAnalyzer）；重复点击用 analyzing 守卫。
 * 5. 未配置 AI 时不自动用 Mock：按钮置灰并提示去配置，仅手动录入可用。
 * 6. 原始图（images/original/）与干净题图（images/clean/）分离：干净题图须显式“设为干净题图”另存。
 */
@Composable
fun CaptureScreen(navController: NavController) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var status by remember { mutableStateOf("请选择拍照或从相册选择。") }
    var processed by remember { mutableStateOf<FileStore.ProcessedImage?>(null) }
    var bitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    // 裁剪框（归一化 0..1），拖动绘制；null = 全图
    var cropStart by remember { mutableStateOf<Offset?>(null) }
    var cropEnd by remember { mutableStateOf<Offset?>(null) }
    // 遮挡模式：拖动框选多个区域，应用后涂黑
    var maskMode by remember { mutableStateOf(false) }
    var masks by remember { mutableStateOf<List<FileStore.CropRect>>(emptyList()) }
    var analyzing by remember { mutableStateOf(false) }
    var analyzeJob by remember { mutableStateOf<Job?>(null) }
    // 待跳转的确认页草稿 ID：导航须由组合内的副作用发起（见下 LaunchedEffect）。
    var pendingConfirmId by remember { mutableStateOf<String?>(null) }

    // 导航根因（run 46203883348）：直接在协程里调 navController.navigate()，
    // 协程在 Room 挂起后恢复时调用，会落在 NavHost 转场/组合的不一致时机，
    // 新 NavBackStackEntry 的 Lifecycle 停在 INITIALIZED——确认页不显示，
    // 关 Activity 时 NavController 试图把它移到 DESTROYED 而崩溃
    // （IllegalStateException: State must be at least CREATED to move to DESTROYED）。
    // 改为状态驱动：Room 写完后只置 pendingConfirmId，由下面的 LaunchedEffect
    // 在组合的副作用阶段发起导航；页面离组合时 effect 取消，导航不会落到已死的栈上。
    LaunchedEffect(pendingConfirmId) {
        val id = pendingConfirmId ?: return@LaunchedEffect
        pendingConfirmId = null
        navController.navigate(Routes.confirm(id))
    }
    // V0.2：进程重建可恢复的关键状态（路径字符串，而非内存中的 Uri/对象）
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var processedPath by rememberSaveable { mutableStateOf<String?>(null) }
    var processedSha by rememberSaveable { mutableStateOf<String?>(null) }
    var cleanPath by rememberSaveable { mutableStateOf<String?>(null) }

    // 恢复：重建后按已保存路径重载预览图。
    LaunchedEffect(processedPath) {
        val path = processedPath
        if (path != null && bitmap == null) {
            runCatching {
                val file = container.fileStore.resolve(path)
                bitmap = file.toImageBitmap()
                val sha = processedSha ?: top.haice.errorhunter.domain.Hashing.sha256Hex(file.readBytes())
                processed = FileStore.ProcessedImage(path, sha, 0, 0)
            }.onFailure { status = "预览恢复失败，请重新拍照或选择图片。" }
        }
    }

    fun loadPreview(p: FileStore.ProcessedImage) {
        processed = p
        processedPath = p.relativePath
        processedSha = p.sha256
        bitmap = container.fileStore.resolve(p.relativePath).toImageBitmap()
        cropStart = null; cropEnd = null
        masks = emptyList()
    }

    // 仅仪器测试：container.testCaptureSeedPath 指向已处理图片时直接加载
    // 预览（与相册导入走同一条 loadPreview），消费一次后清掉。
    LaunchedEffect(Unit) {
        val seed = container.testCaptureSeedPath ?: return@LaunchedEffect
        container.testCaptureSeedPath = null
        runCatching {
            val file = container.fileStore.resolve(seed)
            val sha = top.haice.errorhunter.domain.Hashing.sha256Hex(file.readBytes())
            loadPreview(FileStore.ProcessedImage(seed, sha, 0, 0))
        }.onFailure { status = "测试图片加载失败：${it.message}" }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) {
            val path = cameraPath
            if (path != null) {
                scope.launch {
                    runCatching { container.fileStore.importImage(Uri.fromFile(File(path)), "orig-${UUID.randomUUID()}.jpg") }
                        .onSuccess { loadPreview(it); status = "已导入脱敏副本（已清除 EXIF）。拖动图片可框选裁剪范围。" }
                        .onFailure { status = "导入失败：${it.message}" }
                }
            } else status = "拍照回来了，但临时文件记录丢失，请重新拍照。"
        } else status = "已取消拍照。"
    }

    fun launchCamera() {
        val file = File(context.cacheDir, "camera-${UUID.randomUUID()}.jpg")
        cameraPath = file.absolutePath
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        // A01：设备无相机应用时 TakePicture 会抛 ActivityNotFoundException，必须接住给提示，不得崩溃。
        runCatching { cameraLauncher.launch(uri) }
            .onFailure { status = "未找到相机应用，无法拍照。请改用“从相册选择”。" }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera()
        else status = "没有相机权限，无法拍照。请在系统设置 → 应用 → 错题猎人 → 权限中开启相机权限，或改用“从相册选择”。"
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

    val choice = container.analyzerChoice()
    val analyzer = container.analyzer()
    val aiHint = when (choice) {
        AnalyzerChoice.REAL -> "AI：已配置真实代理，可发送千问分析。"
        AnalyzerChoice.MOCK -> "测试模式：模拟分析（结果将打标为“模拟”，不会联网也不会收费）。"
        AnalyzerChoice.NONE -> "未配置 AI 服务：可先手动录入；如需 AI 分析，请到「我的 → AI 设置」配置代理地址与令牌。"
    }

    fun normalizedCropRect(): FileStore.CropRect? {
        val s = cropStart; val e = cropEnd
        if (s == null || e == null || viewSize.width == 0) return null
        return FileStore.CropRect(
            minOf(s.x, e.x) / viewSize.width, minOf(s.y, e.y) / viewSize.height,
            maxOf(s.x, e.x) / viewSize.width, maxOf(s.y, e.y) / viewSize.height,
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = EhPagePadding),
    ) {
        ScreenTitle("拍照 / 导入错题")
        EhCard {
            Text("提示：请检查题图是否含正确答案、错误作答或老师批注；可用“遮挡”涂黑答案/批注，或另存一张干净题图。几何题不可缺失干净题图。", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Text(aiHint, style = MaterialTheme.typography.bodyMedium, color = EhColors.TextSecondary)
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                launchCamera()
            } else {
                permissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }, Modifier.fillMaxWidth()) { Text("拍照") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                // A01：设备无相册选择器时同样不得崩溃。
                runCatching { pickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    .onFailure { status = "未找到相册应用，无法选择图片。" }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("从相册选择") }
        Spacer(Modifier.height(12.dp))
        Text(status)
        bitmap?.let { bmp ->
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxWidth()
                    .onSizeChanged { viewSize = it }
                    .pointerInput(maskMode) {
                        detectDragGestures(
                            onDragStart = { cropStart = it; cropEnd = it },
                            onDragEnd = {
                                if (maskMode) {
                                    normalizedCropRect()?.let { masks = masks + it }
                                    cropStart = null; cropEnd = null
                                }
                            },
                            onDrag = { change, _ -> cropEnd = change.position },
                        )
                    },
            ) {
                Image(bmp, contentDescription = "题目预览", modifier = Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                Canvas(Modifier.matchParentSize()) {
                    val shade = Color(0x88000000.toInt())
                    for (m in masks) {
                        drawRect(Color.Black, Offset(m.left * size.width, m.top * size.height),
                            Size((m.right - m.left) * size.width, (m.bottom - m.top) * size.height))
                    }
                    val s = cropStart; val e = cropEnd
                    if (s != null && e != null) {
                        val left = minOf(s.x, e.x); val top = minOf(s.y, e.y)
                        val right = maxOf(s.x, e.x); val bottom = maxOf(s.y, e.y)
                        drawRect(shade, Offset(0f, 0f), Size(size.width, top))
                        drawRect(shade, Offset(0f, bottom), Size(size.width, size.height - bottom))
                        drawRect(shade, Offset(0f, top), Size(left, bottom - top))
                        drawRect(shade, Offset(right, top), Size(size.width - right, bottom - top))
                        drawRect(if (maskMode) Color.Black else Color.Red, Offset(left, top), Size(right - left, bottom - top), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = {
                    val p = processed ?: return@OutlinedButton
                    scope.launch {
                        runCatching { container.fileStore.rotateImage(p.relativePath, "orig-${UUID.randomUUID()}.jpg", 90f) }
                            .onSuccess { loadPreview(it); status = "已旋转 90°。" }
                            .onFailure { status = "旋转失败：${it.message}" }
                    }
                }, modifier = Modifier.weight(1f)) { Text("旋转 90°") }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = {
                    val p = processed ?: return@OutlinedButton
                    scope.launch {
                        runCatching { container.fileStore.enhanceImage(p.relativePath, "orig-${UUID.randomUUID()}.jpg") }
                            .onSuccess { loadPreview(it); status = "已增强（对比度/亮度提升）。" }
                            .onFailure { status = "增强失败：${it.message}" }
                    }
                }, modifier = Modifier.weight(1f)) { Text("增强") }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                val p = processed ?: return@OutlinedButton
                val rect = normalizedCropRect()
                if (rect == null) { status = "请先在图片上拖动框选裁剪范围（或直接使用全图）。"; return@OutlinedButton }
                scope.launch {
                    runCatching { container.fileStore.cropImage(p.relativePath, "crop-${UUID.randomUUID()}.jpg", rect) }
                        .onSuccess { loadPreview(it); status = "已裁剪。" }
                        .onFailure { status = "裁剪失败：${it.message}" }
                }
            }, Modifier.fillMaxWidth()) { Text("按框选裁剪") }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { maskMode = !maskMode; cropStart = null; cropEnd = null }, modifier = Modifier.weight(1f)) {
                    Text(if (maskMode) "退出遮挡" else "遮挡答案")
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = {
                    val p = processed ?: return@OutlinedButton
                    if (masks.isEmpty()) { status = "请先在“遮挡答案”模式下拖动框选要涂黑的区域。"; return@OutlinedButton }
                    scope.launch {
                        runCatching { container.fileStore.maskImage(p.relativePath, "orig-${UUID.randomUUID()}.jpg", masks) }
                            .onSuccess { loadPreview(it); status = "已涂黑 ${masks.size} 处遮挡区域。" }
                            .onFailure { status = "遮挡失败：${it.message}" }
                    }
                }, modifier = Modifier.weight(1f)) { Text("应用遮挡（${masks.size}）") }
            }
            if (maskMode) Text("遮挡模式：拖动框选要涂黑的答案/批注区域，可框选多处，再点“应用遮挡”。", modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                val p = processed ?: return@OutlinedButton
                scope.launch {
                    runCatching { container.fileStore.saveCleanImage(p.relativePath, "clean-${UUID.randomUUID()}.jpg") }
                        .onSuccess { cleanPath = it.relativePath; status = "已另存干净题图（学生版与复习只用这张图）。" }
                        .onFailure { status = "保存干净题图失败：${it.message}" }
                }
            }, Modifier.fillMaxWidth()) { Text(if (cleanPath == null) "设为干净题图" else "已设干净题图 ✓（点此更新）") }
            Spacer(Modifier.height(12.dp))
            Button(
                enabled = !analyzing && analyzer != null,
                onClick = {
                    val p = processed ?: return@Button
                    val a = analyzer ?: return@Button
                    analyzing = true
                    analyzeJob = scope.launch {
                        try {
                            val child = repo.getFirstChild()
                            if (child == null) { status = "请先完成初次配置。"; return@launch }
                            val source = if (choice == AnalyzerChoice.MOCK) "mock" else "real"
                            // 预算预检（仅真实代理调用；Mock 不计费）：超限阻止新分析，手工录入仍可用
                            if (choice == AnalyzerChoice.REAL && repo.monthCostSoFar() >= top.haice.errorhunter.platform.AiSettingsStore.MONTHLY_BUDGET_CNY) {
                                status = "本月 AI 预算已用完（10 元），本次不发送分析。可改用手动录入。"
                                return@launch
                            }
                            // 草稿状态机：先建 DRAFT → ANALYZING；成功后 NEED_CONFIRM，失败/取消回 DRAFT
                            val draft0 = repo.createDraft(
                                childId = child.id, stemText = "",
                                answerType = "UNKNOWN", correctAnswer = null,
                                primaryNodeId = null,
                                imagePaths = listOf(p.relativePath), imageHashes = listOf(p.sha256),
                                originalAnswer = null, originalWork = null,
                                source = source,
                            )
                            cleanPath?.let { repo.updateDraft(draft0.id) { q -> q.copy(cleanImagePath = it) } }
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
                            val result = a.analyze(req)
                            result.onSuccess { resp ->
                                // V0.2：分析结果立即按 question_id 持久化（进程重启可恢复），不再放内存全局变量。
                                repo.saveAnalysisResult(draft0.id, resp.analysis, source, resp.model, resp.requestId)
                                repo.updateDraft(draft0.id) {
                                    it.copy(stemText = resp.analysis.stemText,
                                        answerType = resp.analysis.answerType,
                                        correctAnswer = resp.analysis.correctAnswer,
                                        primaryNodeId = resp.analysis.primaryNodeId)
                                }
                                repo.updateAttemptEvidence(draft0.id, resp.analysis.originalAnswer, resp.analysis.originalWork)
                                repo.setQuestionStatus(draft0.id, "NEED_CONFIRM")
                                repo.recordUsage(resp.requestId, resp.model, "OK", resp.usage.inputTokens, resp.usage.outputTokens, resp.usage.estimatedCostCny)
                                pendingConfirmId = draft0.id
                            }.onFailure { e ->
                                repo.setQuestionStatus(draft0.id, "DRAFT")
                                status = "分析失败：${mapAnalyzeError(e)}草稿已保留，可改用手动录入。"
                            }
                        } catch (e: CancellationException) {
                            // 取消仅停止等待；上游可能已计费，需告知家长。
                            status = "已取消分析（上游可能已产生费用）。草稿已保留，可稍后重新分析或手动录入。"
                        } finally {
                            analyzing = false
                            analyzeJob = null
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (analyzing) "分析中…" else if (analyzer == null) "发送给千问分析（未配置 AI）" else "发送给千问分析") }
            if (analyzing) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { analyzeJob?.cancel() }, Modifier.fillMaxWidth()) { Text("取消分析") }
            }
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
                        source = "manual",
                    )
                    cleanPath?.let { repo.updateDraft(draft.id) { q -> q.copy(cleanImagePath = it) } }
                    pendingConfirmId = draft.id
                }
            }, Modifier.fillMaxWidth()) { Text("手动录入（不联网）") }
            Text("未点击“发送给千问分析”前，图片不会上传。", modifier = Modifier.padding(top = 8.dp))
        }
    }
}
