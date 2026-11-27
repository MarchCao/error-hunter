package top.haice.errorhunter.ai

import kotlinx.serialization.Serializable

/** 设计书 §4.3 APP 与代理契约 v1（schema_version=1）。 */
@Serializable
data class AnalyzeRequest(
    val requestId: String,
    val schemaVersion: Int = 1,
    val subject: String = "math",
    val grade: Int = 5,
    val knowledgeTreeVersion: String,
    val images: List<AnalyzeImage>,
    val candidateNodes: List<CandidateNode>,
    val parentNote: String = "",
)

@Serializable
data class AnalyzeImage(val role: String, val mime: String, val base64: String)

@Serializable
data class CandidateNode(val id: String, val name: String)

@Serializable
data class AnalyzeResponse(
    val requestId: String,
    val schemaVersion: Int,
    val model: String,
    val promptVersion: String,
    val usage: Usage,
    val analysis: Analysis,
)

@Serializable
data class Usage(val inputTokens: Int, val outputTokens: Int, val estimatedCostCny: Double)

@Serializable
data class StudentSummary(val where: String? = null, val why: String? = null, val next: String? = null)

@Serializable
data class Analysis(
    val stemText: String,
    val answerType: String,
    val needsCleanImage: Boolean,
    val originalAnswer: String? = null,
    val originalWork: String? = null,
    val correctAnswer: String? = null,
    val solutionSteps: List<String> = emptyList(),
    val knowledgeCandidates: List<String> = emptyList(),
    val primaryNodeId: String? = null,
    val errorType: String,
    val evidenceStatus: String,
    val errorLocation: String? = null,
    val observedError: String? = null,
    val possibleCause: String? = null,
    val correctAction: String? = null,
    val tip: String? = null,
    val studentSummary: StudentSummary = StudentSummary(),
    val confidence: Float? = null,
    val warnings: List<String> = emptyList(),
)

@Serializable
data class ErrorBody(val code: String, val message: String, val retryable: Boolean)

@Serializable
data class ErrorResponse(val requestId: String? = null, val error: ErrorBody)

/** 分析器接口：Mock 与真实代理实现同一接口（设计书 M1）。 */
interface QuestionAnalyzer {
    suspend fun analyze(request: AnalyzeRequest): Result<AnalyzeResponse>
}

object AnswerTypes {
    const val NUMERIC = "NUMERIC"
    const val EXPRESSION = "EXPRESSION"
    const val TEXT = "TEXT"
    const val MULTI_PART = "MULTI_PART"
    const val DRAWING = "DRAWING"
    const val UNKNOWN = "UNKNOWN"
    val ALL = setOf(NUMERIC, EXPRESSION, TEXT, MULTI_PART, DRAWING, UNKNOWN)
}

object ErrorTypes {
    const val CONCEPT = "CONCEPT"
    const val CALCULATION = "CALCULATION"
    const val READING = "READING"
    const val PROCEDURE = "PROCEDURE"
    const val UNIT = "UNIT"
    const val RULE = "RULE"
    const val OTHER = "OTHER"
    const val UNKNOWN = "UNKNOWN"
    val ALL = setOf(CONCEPT, CALCULATION, READING, PROCEDURE, UNIT, RULE, OTHER, UNKNOWN)
    val LABELS = mapOf(
        CONCEPT to "概念", CALCULATION to "计算", READING to "审题",
        PROCEDURE to "步骤", UNIT to "单位", RULE to "公式/法则",
        OTHER to "其他", UNKNOWN to "待确认",
    )
}

object EvidenceStatuses {
    const val OBSERVED = "OBSERVED"
    const val INFERRED = "INFERRED"
    const val UNKNOWN = "UNKNOWN"
    val ALL = setOf(OBSERVED, INFERRED, UNKNOWN)
}
