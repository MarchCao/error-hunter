package top.haice.errorhunter.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * V0.2：真实 AI 连接检测。
 * 调代理的 GET /health（无需令牌，不泄露配置），返回模型、Mock 模式、月度用量与预算。
 * 检测本身不产生分析费用、不发送作业内容；失败时返回中文原因。
 * 结果展示在“我的 → AI 设置”；用量同时记入 analysis_usage（分析调用时）。
 */
data class AiConnectionResult(
    val reachable: Boolean,
    val provider: String = "阿里云百炼（经代理）",
    val model: String? = null,
    val mockMode: Boolean? = null,
    val keyConfigured: Boolean? = null,
    val monthCostCny: Double? = null,
    val budgetCny: Double? = null,
    val message: String,
)

@Serializable
data class HealthResponse(
    val status: String = "",
    val model: String? = null,
    @SerialName("mock_mode") val mockMode: Boolean? = null,
    @SerialName("key_configured") val keyConfigured: Boolean? = null,
    @SerialName("month_cost_cny") val monthCostCny: Double? = null,
    @SerialName("budget_cny") val budgetCny: Double? = null,
)

class AiConnectionChecker(
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun check(proxyUrl: String): AiConnectionResult = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(proxyUrl.trimEnd('/') + "/health").get().build()
            client.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext AiConnectionResult(
                        reachable = false,
                        message = "代理返回 ${resp.code}：请检查代理地址是否正确、服务是否在运行。",
                    )
                }
                val health = runCatching { json.decodeFromString(HealthResponse.serializer(), text) }.getOrNull()
                    ?: return@withContext AiConnectionResult(
                        reachable = false, message = "代理返回结构无效：请确认代理版本。",
                    )
                AiConnectionResult(
                    reachable = true,
                    model = health.model,
                    mockMode = health.mockMode,
                    keyConfigured = health.keyConfigured,
                    monthCostCny = health.monthCostCny,
                    budgetCny = health.budgetCny,
                    message = when {
                        health.mockMode == true -> "已连通，但代理处于模拟模式：不会调用真实千问。"
                        health.keyConfigured == false -> "已连通，但代理未配置 API Key：真实分析不可用，请先配置。"
                        else -> "连接正常：可调用真实千问分析。"
                    },
                )
            }
        } catch (e: Exception) {
            AiConnectionResult(
                reachable = false,
                message = "无法连接代理：${mapAnalyzeError(e)}",
            )
        }
    }
}
