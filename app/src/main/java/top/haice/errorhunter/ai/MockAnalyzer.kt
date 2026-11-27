package top.haice.errorhunter.ai

import kotlinx.coroutines.delay
import java.util.UUID

/**
 * MockAnalyzer（设计书 M1）：返回 §4.3 示例结构的可信模拟数据，不联网、不花钱。
 * 模拟数据固定以设计书示例题为准（3.6÷0.4），便于家长按示例核对确认流程。
 */
class MockAnalyzer : QuestionAnalyzer {
    override suspend fun analyze(request: AnalyzeRequest): Result<AnalyzeResponse> {
        delay(600) // 模拟网络耗时，便于观察加载态
        val analysis = Analysis(
            stemText = "计算：3.6 ÷ 0.4",
            answerType = AnswerTypes.NUMERIC,
            needsCleanImage = false,
            originalAnswer = "0.9",
            originalWork = "3.6 ÷ 4 = 0.9",
            correctAnswer = "9",
            solutionSteps = listOf("被除数和除数同时乘10", "36 ÷ 4 = 9"),
            knowledgeCandidates = listOf("M_DEC_DIV_02"),
            primaryNodeId = "M_DEC_DIV_02",
            errorType = ErrorTypes.RULE,
            evidenceStatus = EvidenceStatuses.OBSERVED,
            errorLocation = "除数变为4的步骤",
            observedError = "被除数仍为3.6，未同步扩大10倍",
            possibleCause = "可能未正确运用商不变规律",
            correctAction = "两个数同时扩大10倍，再计算",
            tip = "除数变整数，被除数同步走",
            studentSummary = StudentSummary(
                where = "只移动了除数的小数点",
                why = "可能忘了商不变规律",
                next = "两个数同时扩大10倍",
            ),
            confidence = 0.87f,
            warnings = listOf("模拟数据：未调用真实千问服务"),
        )
        return Result.success(
            AnalyzeResponse(
                requestId = request.requestId,
                schemaVersion = 1,
                model = "mock-qwen3-vl-plus",
                promptVersion = "prompt-v1-mock",
                usage = Usage(inputTokens = 0, outputTokens = 0, estimatedCostCny = 0.0),
                analysis = analysis,
            ),
        )
    }
}
