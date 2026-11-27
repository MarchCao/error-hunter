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

    companion object {
        private const val KEY_URL = "proxy_url"
        private const val KEY_TOKEN = "proxy_token"
        /** 初始预算每月 10 元（应用/代理预算，不等于供应商硬性封顶）。 */
        const val MONTHLY_BUDGET_CNY = 10.0
    }
}
