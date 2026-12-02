package top.haice.errorhunter.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.haice.errorhunter.ai.AiConnectionResult
import top.haice.errorhunter.data.repository.ErrorHunterRepository
import top.haice.errorhunter.platform.AiSettingsStore
import top.haice.errorhunter.ui.EhCard
import top.haice.errorhunter.ui.EhPagePadding
import top.haice.errorhunter.ui.EhSectionTitle
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.Routes
import top.haice.errorhunter.ui.ScreenTitle
import top.haice.errorhunter.ui.theme.EhColors

/** V0.2 设置与备份：AI 连接检测、模拟数据管理、PIN（可选儿童保护）、备份/恢复、删除数据。 */
@Composable
fun SettingsScreen(navController: NavController) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    var childInfo by remember { mutableStateOf("") }
    var monthCost by remember { mutableStateOf(0.0) }
    var proxyUrl by remember { mutableStateOf(container.aiSettings.proxyUrl() ?: "") }
    var proxyToken by remember { mutableStateOf("") }
    var mockEnabled by remember { mutableStateOf(container.aiSettings.isMockEnabled()) }
    var mockCount by remember { mutableStateOf(0) }
    var pinEnabled by remember { mutableStateOf(container.pinStore.isPinEnabled()) }
    var pinSet by remember { mutableStateOf(container.pinStore.isPinSet()) }
    var oldPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var backupPassword by remember { mutableStateOf("") }
    var restorePassword by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var health by remember { mutableStateOf<AiConnectionResult?>(null) }
    var checking by remember { mutableStateOf(false) }
    var pendingBackup by remember { mutableStateOf<ByteArray?>(null) }
    var restoreCandidate by remember { mutableStateOf<ErrorHunterRepository.RestorePrecheck?>(null) }
    var restoring by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showClearMock by remember { mutableStateOf(false) }

    suspend fun refreshMockCount() {
        val child = repo.getFirstChild()
        mockCount = if (child != null) repo.getMockQuestions(child.id).size else 0
    }
    LaunchedEffect(Unit) {
        val child = repo.getFirstChild()
        childInfo = child?.let { "${it.nickname} · 五年级数学 · 教材：人教版（暂定/待核对）" } ?: "未建档"
        monthCost = repo.monthCostSoFar()
        refreshMockCount()
    }

    val backupSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val bytes = pendingBackup
        if (uri != null && bytes != null) {
            scope.launch {
                runCatching {
                    // 文件写出在 IO 线程做。
                    withContext(Dispatchers.IO) {
                        container.appContext.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    }
                }.onSuccess { status = "备份已保存（AES-256-GCM 加密，不含 PIN 与代理令牌）。" }
                    .onFailure { status = "备份保存失败：${it.message}" }
            }
        }
        pendingBackup = null
    }
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                // 恢复入口预检（小g Review 7271709502，第 1 项）：选文件后先做
                // 解密、解码、清单版本与节点引用预检，全过才产生候选、才可确认；
                // 失败不留旧候选。文件读写与密钥派生在 IO 线程做。
                val bytes = withContext(Dispatchers.IO) {
                    container.appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }
                if (bytes == null) {
                    restoreCandidate = null
                    status = "无法读取备份文件。"
                    return@launch
                }
                repo.precheckRestore(container.appContext, container.backupManager, bytes, restorePassword)
                    .onSuccess { precheck ->
                        restoreCandidate = precheck
                        status = "备份预检通过：${precheck.childCount} 个孩子、${precheck.questionCount} 道题，知识树 ${precheck.treeVersion}。点“确认恢复”将完整替换本地数据。"
                    }.onFailure {
                        restoreCandidate = null
                        status = "备份预检失败：${it.message}。原数据未动。"
                    }
            }
        } else {
            // 文件选择器里取消：旧候选已在点重选时清掉，这里再确认一次，
            // 旧结果不得重新点亮确认（小g 7312151298 第 2 条）。
            restoreCandidate = null
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = EhPagePadding),
    ) {
        ScreenTitle("我的")
        Text("孩子：$childInfo", style = MaterialTheme.typography.bodyMedium, color = EhColors.TextSecondary)
        Spacer(Modifier.height(16.dp))

        // ---- AI 设置 ----
        EhSectionTitle("AI 设置")
        Spacer(Modifier.height(8.dp))
        EhCard {
            val modeText = when {
                container.aiSettings.isAiConfigured() -> "真实代理（阿里云百炼）"
                mockEnabled -> "测试模式（模拟分析，仅用于验证流程）"
                else -> "未配置 AI：仅可手动录入"
            }
            Text("当前模式：$modeText", style = MaterialTheme.typography.bodyLarge)
            Text(
                "本月已用：${"%.2f".format(monthCost)} 元 / 预算 ${AiSettingsStore.MONTHLY_BUDGET_CNY} 元",
                style = MaterialTheme.typography.bodyMedium,
                color = EhColors.TextSecondary,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = proxyUrl, onValueChange = { proxyUrl = it }, label = { Text("代理地址（例如 http://192.168.1.10:8000）") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = proxyToken, onValueChange = { proxyToken = it }, label = { Text("代理访问令牌（可轮换）") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                visualTransformation = PasswordVisualTransformation())
            Spacer(Modifier.height(12.dp))
            Button(onClick = {
                container.aiSettings.save(proxyUrl, proxyToken)
                status = "代理配置已保存（令牌加密存储，API Key 永不进客户端）。"
            }, Modifier.fillMaxWidth()) { Text("保存 AI 配置") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                checking = true
                scope.launch {
                    val url = proxyUrl.ifBlank { container.aiSettings.proxyUrl() }
                    health = if (url.isNullOrBlank()) {
                        AiConnectionResult(reachable = false, message = "未配置代理地址，无法检测。请先填写并保存代理地址。")
                    } else {
                        container.aiConnectionChecker.check(url)
                    }
                    checking = false
                }
            }, Modifier.fillMaxWidth(), enabled = !checking) {
                Text(if (checking) "检测中…" else "检测 AI 连接")
            }
            health?.let { h ->
                Spacer(Modifier.height(8.dp))
                Text(h.message, style = MaterialTheme.typography.bodyMedium, color = if (h.reachable) EhColors.Correct else EhColors.Error)
                h.model?.let { Text("模型：$it", style = MaterialTheme.typography.bodyMedium) }
                h.monthCostCny?.let { Text("代理侧本月费用：${"%.2f".format(it)} 元", style = MaterialTheme.typography.bodyMedium) }
                if (h.mockMode == true) Text("代理处于模拟模式，不会调用真实千问。", style = MaterialTheme.typography.bodyMedium, color = EhColors.AccentAmber)
                if (h.keyConfigured == false) Text("代理未配置 API Key，真实分析不可用。", style = MaterialTheme.typography.bodyMedium, color = EhColors.AccentAmber)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                container.aiSettings.clear()
                proxyUrl = ""; proxyToken = ""
                status = "已清除代理配置。未开启测试模式时仅可手动录入。"
            }, Modifier.fillMaxWidth()) { Text("清除代理配置") }
        }

        // ---- 模拟数据（测试模式） ----
        Spacer(Modifier.height(16.dp))
        EhSectionTitle("测试模式（模拟数据）")
        Spacer(Modifier.height(8.dp))
        EhCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("模拟分析开关", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "仅用于开发/测试验证流程。开启后，未配置 AI 时可用模拟分析；模拟结果一律打标，不冒充真实。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(checked = mockEnabled, onCheckedChange = {
                    mockEnabled = it
                    container.aiSettings.setMockEnabled(it)
                    status = if (it) "已开启模拟分析（测试模式）。" else "已关闭模拟分析。"
                })
            }
            Spacer(Modifier.height(12.dp))
            Text("已保存的模拟错题：$mockCount 道", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { navController.navigate(Routes.LIBRARY) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("在错题本中查看模拟数据") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showClearMock = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = mockCount > 0,
            ) { Text("清理全部模拟数据") }
            Text(
                "清理只删模拟错题与图片，真实/手动数据不受影响。模拟错题也可逐题用真实 AI 重新分析。",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (showClearMock) {
            AlertDialog(
                onDismissRequest = { showClearMock = false },
                title = { Text("清理模拟数据？") },
                text = { Text("将删除全部 $mockCount 道模拟错题及相关图片。真实与手动录入的错题不受影响。") },
                confirmButton = {
                    Button(onClick = {
                        scope.launch {
                            val child = repo.getFirstChild()
                            if (child != null) {
                                val paths = repo.deleteMockQuestions(child.id)
                                paths.forEach { container.fileStore.delete(it) }
                            }
                            refreshMockCount()
                            status = "模拟数据已清理。"
                            showClearMock = false
                        }
                    }) { Text("确认清理") }
                },
                dismissButton = { TextButton(onClick = { showClearMock = false }) { Text("取消") } },
            )
        }

        // ---- 儿童保护 PIN（可选，默认关闭） ----
        Spacer(Modifier.height(16.dp))
        EhSectionTitle("儿童保护（PIN，可选）")
        Spacer(Modifier.height(8.dp))
        EhCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("家长 PIN 保护", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "默认关闭，不阻碍正常使用。开启后，学生模式返回家长页面、进程重启后首次进入家长功能需要验证 PIN。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(checked = pinEnabled, onCheckedChange = { enabled ->
                    if (enabled && !pinSet) {
                        status = "请先在下方设置 PIN（4–6 位数字），再开启保护。"
                    } else {
                        pinEnabled = enabled
                        container.pinStore.setPinEnabled(enabled)
                        status = if (enabled) "已开启家长 PIN 保护。" else "已关闭家长 PIN 保护，不再要求验证。"
                    }
                })
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = oldPin, onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) oldPin = it },
                label = { Text("当前 PIN（修改时填写；首次设置可留空）") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = newPin, onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) newPin = it },
                label = { Text("新 PIN（4–6 位数字）") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                if (!pinSet) {
                    // 首次设置：直接设 PIN 并开启
                    if (container.pinStore.setPin(newPin)) {
                        pinSet = true
                        pinEnabled = true
                        container.pinStore.setPinEnabled(true)
                        status = "PIN 已设置并开启保护。"
                    } else status = "新 PIN 须为 4–6 位数字。"
                } else {
                    when (container.pinStore.verify(oldPin)) {
                        is top.haice.errorhunter.platform.PinStore.VerifyResult.OK -> {
                            status = if (container.pinStore.setPin(newPin)) "PIN 已修改。" else "新 PIN 须为 4–6 位数字。"
                        }
                        else -> status = "当前 PIN 错误。"
                    }
                }
            }, Modifier.fillMaxWidth()) { Text(if (pinSet) "修改 PIN" else "设置 PIN 并开启保护") }
        }

        // ---- 教材 ----
        Spacer(Modifier.height(16.dp))
        EhSectionTitle("教材")
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { navController.navigate(Routes.TEXTBOOKS) }, Modifier.fillMaxWidth()) { Text("教材管理（导入 PDF / 章节映射）") }

        // ---- 备份 / 恢复 ----
        Spacer(Modifier.height(16.dp))
        EhSectionTitle("备份 / 恢复")
        Spacer(Modifier.height(8.dp))
        EhCard {
            Text(
                "备份为 AES-256-GCM 密码保护归档；备份密码由家长设置，不自动存储；不含 PIN 与代理令牌。",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = backupPassword, onValueChange = { backupPassword = it }, label = { Text("备份密码（导出时设置）") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                visualTransformation = PasswordVisualTransformation())
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                if (backupPassword.length < 6) { status = "备份密码至少 6 位。"; return@Button }
                scope.launch {
                    // 快照构建与加密（含密钥派生）在 IO 线程做；保存器在主线程调起。
                    val bytes = withContext(Dispatchers.IO) {
                        val snap = repo.buildBackupSnapshot()
                        container.backupManager.exportFromSnapshot(backupPassword, "math-g5-v1", snap)
                    }
                    pendingBackup = bytes
                    backupSaver.launch("error-hunter-backup.ehb")
                }
            }, Modifier.fillMaxWidth()) { Text("导出加密备份") }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = restorePassword, onValueChange = {
                restorePassword = it
                // 改密码使已预检的候选失效（它是用旧密码验证的），清除旧候选。
                restoreCandidate = null
            }, label = { Text("备份密码（恢复时输入）") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                visualTransformation = PasswordVisualTransformation())
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                // 重选备份开始时立即清旧候选：旧确认入口马上消失，不能等新预检
                // 出结果（小g 7312151298 第 1 条）；确认状态绑定当前文件与密码。
                restoreCandidate = null
                restorePicker.launch(arrayOf("*/*"))
            }, Modifier.fillMaxWidth()) { Text("选择备份文件并校验") }
            restoreCandidate?.let { candidate ->
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    // 确认时不再解密一次：直接用已预检通过的快照恢复。
                    // restoring 禁重复提交；成功与失败都清除候选。
                    if (restoring) return@Button
                    restoring = true
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                repo.restoreSnapshot(candidate.snapshot, container.appContext)
                            }
                        }.onSuccess {
                            status = "恢复完成：已完整替换本地数据。"
                        }.onFailure {
                            status = "恢复失败：${it.message}。原数据未动。"
                        }
                        restoreCandidate = null
                        restoring = false
                    }
                }, enabled = !restoring, modifier = Modifier.fillMaxWidth()) { Text(if (restoring) "正在恢复…" else "确认恢复（替换本地数据）") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    restoreCandidate = null
                    status = "已取消恢复。"
                }, Modifier.fillMaxWidth()) { Text("取消") }
            }
        }

        status?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = EhColors.Primary)
        }

        // ---- 删除数据 ----
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { showDelete = true }, Modifier.fillMaxWidth()) { Text("删除全部本地数据") }
        if (showDelete) {
            AlertDialog(
                onDismissRequest = { showDelete = false },
                title = { Text("删除全部数据？") },
                text = { Text("将删除本机全部孩子档案、错题、复习历史与文件。此操作不可恢复。") },
                confirmButton = {
                    Button(onClick = {
                        scope.launch {
                            container.database.clearAllTables()
                            status = "已删除全部本地数据。请重启 APP 重新配置。"
                            showDelete = false
                        }
                    }) { Text("确认删除") }
                },
                dismissButton = { TextButton(onClick = { showDelete = false }) { Text("取消") } },
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "错题猎人 V0.2 家庭自用版 · 版本 0.2.0 · 仅小学五年级数学",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(16.dp))
    }
}
