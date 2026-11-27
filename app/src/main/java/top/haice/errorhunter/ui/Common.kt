package top.haice.errorhunter.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import top.haice.errorhunter.AppContainer
import top.haice.errorhunter.platform.PinStore

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer 未提供") }

/** 家长 PIN 验证弹窗。验证通过后执行 onUnlocked。进程重启后必须重新验证。 */
@Composable
fun PinDialog(title: String, onDismiss: () -> Unit, onUnlocked: () -> Unit) {
    val container = LocalContainer.current
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text("请输入家长 PIN（4–6 位数字）。学生模式下返回家长页面需要 PIN。")
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) pin = it },
                    label = { Text("家长 PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            Button(onClick = {
                when (val r = container.pinStore.verify(pin)) {
                    is PinStore.VerifyResult.OK -> onUnlocked()
                    is PinStore.VerifyResult.Wrong -> error = "PIN 错误（已错 ${r.fails} 次，连续 5 次锁定 30 秒）"
                    is PinStore.VerifyResult.Locked -> error = "已锁定，请 ${(r.remainingMs / 1000) + 1} 秒后再试"
                    is PinStore.VerifyResult.NOT_SET -> error = "尚未设置 PIN"
                }
            }) { Text("确认") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun ScreenTitle(text: String) {
    Text(text, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp))
}
