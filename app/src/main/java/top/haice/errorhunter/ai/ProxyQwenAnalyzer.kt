package top.haice.errorhunter.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 真实代理分析器（设计书 §4.2/§4.3，M2 接入）。
 * 只与用户控制的代理通信；API Key 只存在代理端，永不进 APK。
 * 超时初值：连接 15s、总调用 90s；禁止隐式多次重试。
 *
 * V0.2：网络 IO 在 Dispatchers.IO 执行（禁止在主线程阻塞调用）；
 * 支持协程取消（取消仅停止等待，并告知家长上游可能已计费）；
 * 异常分级为中文提示（超时 / 断网 / 401 / 429 / 结构无效）。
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
            // V0.2：IO 线程执行 + 可取消；取消时关闭 OkHttp 调用。
            val text = withContext(Dispatchers.IO) {
                suspendCancellableCoroutine { cont ->
                    val call = client.newCall(httpRequest)
                    cont.invokeOnCancellation { call.cancel() }
                    try {
                        call.execute().use { resp ->
                            if (!resp.isSuccessful) {
                                val errText = resp.body?.string().orEmpty()
                                val err = runCatching {
                                    json.decodeFromString(ErrorResponse.serializer(), errText)
                                }.getOrNull()
                                cont.resumeWithException(
                                    ProxyHttpException(resp.code, err?.error?.message ?: errText.take(200)),
                                )
                                return@suspendCancellableCoroutine
                            }
                            cont.resume(resp.body?.string().orEmpty())
                        }
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }
                }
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
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAnalyzeError(e), e))
        }
    }
}

/** 代理返回的非 2xx 状态（附状态码，供分级提示）。 */
class ProxyHttpException(val code: Int, message: String) : IOException(message)

/**
 * V0.2：分析异常分级（纯函数，便于单元测试）。
 * 取消（CancellationException）不在此映射——调用方需区分“用户取消”与“失败”。
 */
fun mapAnalyzeError(e: Throwable): String = when (e) {
    is ProxyHttpException -> when (e.code) {
        401 -> "代理认证失败：请检查代理访问令牌是否正确或已轮换。"
        429 -> "触发限流或预算限制：请稍后再试；手工录入、复习和打印仍可用。"
        413 -> "图片过大：请裁剪后重试。"
        422 -> "AI 返回结构无效：已拒绝该结果，可改用手动录入。"
        502, 503, 504 -> "千问服务暂时不可用（代理返回 ${e.code}）：请稍后再试；可能已产生费用。"
        else -> "代理返回 ${e.code}：${e.message?.take(100) ?: "未知错误"}"
    }
    is SocketTimeoutException -> "分析超时（90 秒）：可能已产生费用，下次请用新请求重试；也可改用手动录入。"
    is UnknownHostException -> "网络不可用：请检查网络后重试；手工录入仍可用。"
    is IOException -> "网络异常：${e.message?.take(100) ?: "请检查网络后重试"}"
    else -> e.message ?: "分析失败，请重试或改用手动录入。"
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
