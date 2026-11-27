package top.haice.errorhunter

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.haice.errorhunter.ai.AnalyzeImage
import top.haice.errorhunter.ai.AnalyzeRequest
import top.haice.errorhunter.ai.AnalysisValidator
import top.haice.errorhunter.ai.CandidateNode
import top.haice.errorhunter.ai.MockAnalyzer
import java.util.UUID

/** 设计书 §4.3：MockAnalyzer 返回示例结构；严格校验器按契约工作。 */
class MockAnalyzerTest {
    private fun request() = AnalyzeRequest(
        requestId = UUID.randomUUID().toString(),
        knowledgeTreeVersion = "math-g5-v1",
        images = listOf(AnalyzeImage("original", "image/jpeg", "aGVsbG8=")),
        candidateNodes = listOf(CandidateNode("M_DEC_DIV_02", "除数是小数的小数除法")),
    )

    @Test fun `mock returns design doc example`() = runTest {
        val resp = MockAnalyzer().analyze(request()).getOrThrow()
        val a = resp.analysis
        assertEquals("计算：3.6 ÷ 0.4", a.stemText)
        assertEquals("9", a.correctAnswer)
        assertEquals("0.9", a.originalAnswer)
        assertEquals("M_DEC_DIV_02", a.primaryNodeId)
        assertEquals("RULE", a.errorType)
        assertEquals("OBSERVED", a.evidenceStatus)
        assertTrue(a.confidence!! in 0f..1f)
        assertTrue(a.tip!!.length <= 30)
        assertTrue(a.studentSummary.where!!.length <= 30)
        assertTrue(AnalysisValidator.validate(a, setOf("M_DEC_DIV_02")).isEmpty())
    }

    @Test fun `validator rejects node outside whitelist`() = runTest {
        val a = MockAnalyzer().analyze(request()).getOrThrow().analysis
        val errors = AnalysisValidator.validate(a, setOf("M_MUL_01"))
        assertTrue(errors.any { it.contains("M_DEC_DIV_02") })
    }

    @Test fun `validator rejects out of range confidence`() = runTest {
        val a = MockAnalyzer().analyze(request()).getOrThrow().analysis.copy(confidence = 1.5f)
        assertTrue(AnalysisValidator.validate(a, setOf("M_DEC_DIV_02")).isNotEmpty())
    }
}
