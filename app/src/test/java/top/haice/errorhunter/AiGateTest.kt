package top.haice.errorhunter

import org.junit.Assert.assertEquals
import org.junit.Test
import top.haice.errorhunter.platform.AnalyzerChoice
import top.haice.errorhunter.ai.ProxyHttpException
import top.haice.errorhunter.ai.mapAnalyzeError
import top.haice.errorhunter.platform.selectAnalyzer
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** V0.2：AI 门控选择（正式版禁止自动 Mock）与分析异常分级。 */
class AiGateTest {

    @Test
    fun selectAnalyzer_configuredProxy_winsOverMock() {
        assertEquals(AnalyzerChoice.REAL, selectAnalyzer(proxyConfigured = true, mockEnabled = true))
        assertEquals(AnalyzerChoice.REAL, selectAnalyzer(proxyConfigured = true, mockEnabled = false))
    }

    @Test
    fun selectAnalyzer_mockOnlyWhenExplicitlyEnabled() {
        assertEquals(AnalyzerChoice.MOCK, selectAnalyzer(proxyConfigured = false, mockEnabled = true))
    }

    @Test
    fun selectAnalyzer_unconfiguredDefaultsToNone() {
        // 关键回归：未配置 + 未开测试开关 = 无 AI，仅手动录入，绝不自动回落 Mock。
        assertEquals(AnalyzerChoice.NONE, selectAnalyzer(proxyConfigured = false, mockEnabled = false))
    }

    @Test
    fun mapError_unauthorized() {
        val msg = mapAnalyzeError(ProxyHttpException(401, "认证失败"))
        assertEquals(true, msg.contains("认证失败"))
    }

    @Test
    fun mapError_rateLimited() {
        val msg = mapAnalyzeError(ProxyHttpException(429, "budget"))
        assertEquals(true, msg.contains("限流") || msg.contains("预算"))
        assertEquals(true, msg.contains("手工录入"))
    }

    @Test
    fun mapError_timeout() {
        val msg = mapAnalyzeError(SocketTimeoutException("Read timed out"))
        assertEquals(true, msg.contains("超时"))
    }

    @Test
    fun mapError_offline() {
        val msg = mapAnalyzeError(UnknownHostException("dashscope.aliyuncs.com"))
        assertEquals(true, msg.contains("网络不可用"))
    }

    @Test
    fun mapError_invalidAiResponse() {
        val msg = mapAnalyzeError(ProxyHttpException(422, "bad schema"))
        assertEquals(true, msg.contains("结构无效"))
    }
}
