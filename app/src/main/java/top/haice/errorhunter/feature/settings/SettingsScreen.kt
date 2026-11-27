package top.haice.errorhunter.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import top.haice.errorhunter.platform.AiSettingsStore
import top.haice.errorhunter.platform.BackupManager
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.Routes

/** S09 设置与备份：PIN、孩子资料、教材（首版仅已配置版本）、AI 连接/预算/用量、备份/恢复、删除数据。 */
@Composable
fun SettingsScreen(navController: NavController) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    var childInfo by remember { mutableStateOf("") }
    var monthCost by remember { mutableStateOf(0.0) }
    var proxyUrl by remember { mutableStateOf(container.aiSettings.proxyUrl() ?: "") }
    var proxyToken by remember { mutableStateOf("") }
    var oldPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var backupPassword by remember { mutableStateOf("") }
    var restorePassword by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var pendingBackup by remember { mutableStateOf<ByteArray?>(null) }
    var pendingRestore by remember { mutableStateOf<ByteArray?>(null) }
    var showDelete by remember { mutableStateOf(false) }
    val json = Json { ignoreUnknownKeys = true }

    LaunchedEffect(Unit) {
        val child = repo.getFirstChild()
        childInfo = child?.let { "${it.nickname} · 五年级数学 · 教材：人教版（暂定/待核对）" } ?: "未建档"
        monthCost = repo.monthCostSoFar()
    }

    val backupSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val bytes = pendingBackup
        if (uri != null && bytes != null) {
            scope.launch {
                runCatching {
                    container.appContext.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                }.onSuccess { status = "备份已保存（AES-256-GCM 加密，不含 PIN 与代理令牌）。" }
                    .onFailure { status = "备份保存失败：${it.message}" }
            }
        }
        pendingBackup = null
    }
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = container.appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes == null) { status = "无法读取备份文件。"; return@launch }
                pendingRestore = bytes
                val result = container.backupManager.decryptAndVerify(restorePassword, bytes)
                result.onSuccess { dataJson ->
                    val snap = json.decodeFromString(BackupManager.Snapshot.serializer(), dataJson)
                    status = "备份校验通过：${snap.children.size} 个孩子、${snap.questions.size} 道题。点“确认恢复”将完整替换本地数据。"
                }.onFailure { status = "备份校验失败：${it.message}。原数据未动。" }
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text("设置与备份")
        Spacer(Modifier.height(8.dp))
        Text("孩子：$childInfo")
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = { navController.navigate(Routes.TEXTBOOKS) }, Modifier.fillMaxWidth()) { Text("教材管理（导入 PDF / 章节映射）") }
        Spacer(Modifier.height(16.dp))
        Text("家长 PIN")
        OutlinedTextField(value = oldPin, onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) oldPin = it },
            label = { Text("当前 PIN") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        OutlinedTextField(value = newPin, onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) newPin = it },
            label = { Text("新 PIN（4–6 位数字）") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        Button(onClick = {
            when (container.pinStore.verify(oldPin)) {
                is top.haice.errorhunter.platform.PinStore.VerifyResult.OK -> {
                    status = if (container.pinStore.setPin(newPin)) "PIN 已修改。" else "新 PIN 须为 4–6 位数字。"
                }
                else -> status = "当前 PIN 错误。"
            }
        }, Modifier.fillMaxWidth()) { Text("修改 PIN") }
        Spacer(Modifier.height(16.dp))
        Text("AI 连接（阿里云百炼代理）")
        Text("当前模式：${if (container.aiSettings.proxyUrl().isNullOrBlank()) "模拟（MockAnalyzer，未联网）" else "真实代理"}")
        Text("本月已用：${"%.2f".format(monthCost)} 元 / 预算 ${AiSettingsStore.MONTHLY_BUDGET_CNY} 元")
        OutlinedTextField(value = proxyUrl, onValueChange = { proxyUrl = it }, label = { Text("代理地址（例如 http://192.168.1.10:8000）") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(value = proxyToken, onValueChange = { proxyToken = it }, label = { Text("代理访问令牌（可轮换）") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            visualTransformation = PasswordVisualTransformation())
        Button(onClick = {
            container.aiSettings.save(proxyUrl, proxyToken)
            status = "代理配置已保存（令牌加密存储，API Key 永不进客户端）。"
        }, Modifier.fillMaxWidth()) { Text("保存 AI 配置") }
        OutlinedButton(onClick = {
            container.aiSettings.clear()
            proxyUrl = ""; proxyToken = ""
            status = "已清除代理配置，回到模拟模式。"
        }, Modifier.fillMaxWidth()) { Text("清除代理配置（回模拟模式）") }
        Spacer(Modifier.height(16.dp))
        Text("备份 / 恢复")
        Text("备份为 AES-256-GCM 密码保护归档；备份密码由家长设置，不自动存储；不含 PIN 与代理令牌。")
        OutlinedTextField(value = backupPassword, onValueChange = { backupPassword = it }, label = { Text("备份密码（导出时设置）") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            visualTransformation = PasswordVisualTransformation())
        Button(onClick = {
            if (backupPassword.length < 6) { status = "备份密码至少 6 位。"; return@Button }
            scope.launch {
                val snap = repo.buildBackupSnapshot()
                pendingBackup = container.backupManager.exportFromSnapshot(backupPassword, "math-g5-v1", snap)
                backupSaver.launch("error-hunter-backup.ehb")
            }
        }, Modifier.fillMaxWidth()) { Text("导出加密备份") }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = restorePassword, onValueChange = { restorePassword = it }, label = { Text("备份密码（恢复时输入）") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            visualTransformation = PasswordVisualTransformation())
        OutlinedButton(onClick = { restorePicker.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text("选择备份文件并校验") }
        pendingRestore?.let { bytes ->
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                scope.launch {
                    val result = container.backupManager.decryptAndVerify(restorePassword, bytes)
                    result.onSuccess { dataJson ->
                        val snap = json.decodeFromString(BackupManager.Snapshot.serializer(), dataJson)
                        repo.restoreSnapshot(snap)
                        status = "恢复完成：已完整替换本地数据。"
                        pendingRestore = null
                    }.onFailure { status = "恢复失败：${it.message}。原数据未动。" }
                }
            }, Modifier.fillMaxWidth()) { Text("确认恢复（替换本地数据）") }
        }
        status?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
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
        Text("错题猎人 V0.1 家庭自用版 · 版本 0.1.0-m1 · 仅小学五年级数学")
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { navController.popBackStack() }, Modifier.fillMaxWidth()) { Text("返回") }
    }
}
