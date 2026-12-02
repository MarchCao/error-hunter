package top.haice.errorhunter.platform

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** 代理配置（设计书 §4.2）：只保存可轮换的代理访问令牌（加密存储），API Key 永不进客户端。 */
class AiSettingsStore(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context.applicationContext,
        "ai_prefs",
        MasterKey.Builder(context.applicationContext).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    fun proxyUrl(): String? = prefs.getString(KEY_URL, null)
    fun proxyToken(): String? = prefs.getString(KEY_TOKEN, null)
    fun save(proxyUrl: String, token: String) {
        prefs.edit().putString(KEY_URL, proxyUrl.trim()).putString(KEY_TOKEN, token.trim()).apply()
    }
    fun clear() {
        prefs.edit().remove(KEY_URL).remove(KEY_TOKEN).apply()
    }

    /**
     * V0.2：模拟分析显式开关，默认关闭。
     * 关闭时未配置代理 = 无 AI 可用（仅手动录入），正式版本禁止自动回落到 Mock。
     * 开启后模拟结果必须打标 source=mock，且仅用于开发/测试验证流程。
     */
    fun isMockEnabled(): Boolean = prefs.getBoolean(KEY_MOCK_ENABLED, false)
    fun setMockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MOCK_ENABLED, enabled).apply()
    }

    /** 是否已配置真实代理（URL + 令牌均非空）。 */
    fun isAiConfigured(): Boolean = !proxyUrl().isNullOrBlank() && !proxyToken().isNullOrBlank()

    companion object {
        private const val KEY_URL = "proxy_url"
        private const val KEY_TOKEN = "proxy_token"
        private const val KEY_MOCK_ENABLED = "mock_enabled"
        /** 初始预算每月 10 元（应用/代理预算，不等于供应商硬性封顶）。 */
        const val MONTHLY_BUDGET_CNY = 10.0
    }
}

/**
 * V0.2：AI 分析器选择（纯函数，便于单元测试）。
 * 优先级：已配置真实代理 → 真实分析器；未配置 + 模拟开关开 → Mock；否则无 AI。
 */
enum class AnalyzerChoice { REAL, MOCK, NONE }

fun selectAnalyzer(proxyConfigured: Boolean, mockEnabled: Boolean): AnalyzerChoice = when {
    proxyConfigured -> AnalyzerChoice.REAL
    mockEnabled -> AnalyzerChoice.MOCK
    else -> AnalyzerChoice.NONE
}
