package top.haice.errorhunter.ai

import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 真实代理分析器（设计书 §4.2/§4.3，M2 接入）。
 * 只与用户控制的代理通信；API Key 只存在代理端，永不进 APK。
 * 超时初值：连接 15s、总调用 90s；禁止隐式多次重试。
 */
class ProxyQwenAnalyzer(
    private val baseUrl: String,
    private val accessToken: String,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : QuestionAnalyzer {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(75, TimeUnit.SECONDS)
        .build()

    override suspend fun analyze(request: AnalyzeRequest): Result<AnalyzeResponse> {
        return try {
            val body = json.encodeToString(AnalyzeRequest.serializer(), request)
                .toRequestBody("application/json".toMediaType())
            val httpRequest = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/v1/analyze")
                .header("Authorization", "Bearer $accessToken")
                .post(body)
                .build()
            client.newCall(httpRequest).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val err = runCatching {
                        json.decodeFromString(ErrorResponse.serializer(), text)
                    }.getOrNull()
                    return Result.failure(
                        IllegalStateException(
                            "代理返回 ${resp.code}：${err?.error?.message ?: text.take(200)}",
                        ),
                    )
                }
                val parsed = runCatching {
                    json.decodeFromString(AnalyzeResponse.serializer(), text)
                }.getOrElse {
                    return Result.failure(IllegalStateException("代理返回结构无效：${it.message}"))
                }
                val validation = AnalysisValidator.validate(parsed.analysis, request.candidateNodes.map { it.id }.toSet())
                if (validation.isNotEmpty()) {
                    return Result.failure(
                        IllegalStateException("AI 结果校验失败：${validation.joinToString("; ")}"),
                    )
                }
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

/** 设计书 §4.3 字段约束：严格类型与业务校验，不以默认值伪造有效分析。 */
object AnalysisValidator {
    fun validate(a: Analysis, candidateNodeIds: Set<String>): List<String> {
        val errors = mutableListOf<String>()
        if (a.answerType !in AnswerTypes.ALL) errors += "answer_type 非法：${a.answerType}"
        if (a.errorType !in ErrorTypes.ALL) errors += "error_type 非法：${a.errorType}"
        if (a.evidenceStatus !in EvidenceStatuses.ALL) errors += "evidence_status 非法：${a.evidenceStatus}"
        if (a.confidence != null && (a.confidence < 0f || a.confidence > 1f)) errors += "confidence 超出 0~1"
        if (a.solutionSteps.size > 12) errors += "solution_steps 超过 12 条"
        if (a.knowledgeCandidates.size > 3) errors += "knowledge_candidates 超过 3 个"
        for (id in a.knowledgeCandidates) {
            if (id !in candidateNodeIds) errors += "候选节点不在白名单：$id"
        }
        if (a.primaryNodeId != null && a.primaryNodeId !in a.knowledgeCandidates) {
            errors += "主节点不在候选中：${a.primaryNodeId}"
        }
        if ((a.tip?.length ?: 0) > 30) errors += "tip 超过 30 字"
        listOf(a.studentSummary.where, a.studentSummary.why, a.studentSummary.next).forEach {
            if ((it?.length ?: 0) > 30) errors += "student_summary 子项超过 30 字"
        }
        return errors
    }
}
