package top.haice.errorhunter.feature.onboarding

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.haice.errorhunter.ui.LocalContainer

/** S01 初次配置：昵称（非真实姓名）、年级、教材、家长 PIN、隐私与云端分析说明；无网络可完成。 */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    var nickname by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text("欢迎使用错题猎人")
        Spacer(Modifier.height(8.dp))
        Text("家庭自用版 · 小学五年级数学。数据只保存在本机；只有家长主动点击“发送给千问分析”时，才会把脱敏后的题目图片发给阿里云百炼服务分析。不同意也可以只用手工录入。")
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = nickname, onValueChange = { nickname = it },
            label = { Text("孩子昵称（不要用真实姓名）") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Text("年级：五年级（首版仅支持五年级数学）")
        Text("教材：人教版（暂定候选，待家长核对后锁定）")
        Spacer(Modifier.height(8.dp))
        Text("家长 PIN（可选）：开启儿童保护后，学生返回家长页面需要验证 PIN。留空则不开启，正常使用不受影响。")
        OutlinedTextField(
            value = pin, onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) pin = it },
            label = { Text("家长 PIN（4–6 位数字，可留空）") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = pin2, onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) pin2 = it },
            label = { Text("再次输入家长 PIN") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(),
        )
        error?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(16.dp))
        Button(
            enabled = !busy,
            onClick = {
                when {
                    nickname.isBlank() -> error = "请填写孩子昵称"
                    pin != pin2 -> error = "两次输入的 PIN 不一致"
                    // V0.2：PIN 可选。留空 = 不开启儿童保护；填写则设置并开启。
                    pin.isNotBlank() && !container.pinStore.setPin(pin) -> error = "PIN 须为 4–6 位数字"
                    else -> {
                        busy = true
                        if (pin.isNotBlank()) container.pinStore.setPinEnabled(true)
                        scope.launch {
                            repo.createChild(nickname.trim(), 5, "PEP_PROVISIONAL")
                            repo.seedKnowledgeTree(container.appContext)
                            onDone()
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "正在创建…" else "开始使用") }
    }
}
