package top.haice.errorhunter

import android.content.Context
import top.haice.errorhunter.ai.MockAnalyzer
import top.haice.errorhunter.ai.ProxyQwenAnalyzer
import top.haice.errorhunter.ai.QuestionAnalyzer
import top.haice.errorhunter.data.local.AppDatabase
import top.haice.errorhunter.data.repository.ErrorHunterRepository
import top.haice.errorhunter.platform.AiSettingsStore
import top.haice.errorhunter.platform.BackupManager
import top.haice.errorhunter.platform.FileStore
import top.haice.errorhunter.platform.PdfExporter
import top.haice.errorhunter.ai.MockTocRecognizer
import top.haice.errorhunter.ai.TocRecognizer
import top.haice.errorhunter.platform.PinStore
import top.haice.errorhunter.platform.TextbookStore

/**
 * 手动 DI 容器（设计书 §2：不使用 Hilt）。
 * 默认使用 MockAnalyzer；真实代理分析器在设置页配置代理地址与令牌后才启用。
 */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val database: AppDatabase = AppDatabase.build(appContext)
    val repository: ErrorHunterRepository = ErrorHunterRepository(database)
    val pinStore: PinStore = PinStore(appContext)
    val fileStore: FileStore = FileStore(appContext)
    val pdfExporter: PdfExporter = PdfExporter(appContext)
    val backupManager: BackupManager = BackupManager(appContext)
    val aiSettings: AiSettingsStore = AiSettingsStore(appContext)
    val mockAnalyzer: QuestionAnalyzer = MockAnalyzer()
    val textbookStore: TextbookStore = TextbookStore(appContext)
    val mockTocRecognizer: TocRecognizer = MockTocRecognizer()

    /** 内存中的最近一次分析结果（仅供确认页使用，进程重启即丢；不持久化）。 */
    var lastAnalysis: top.haice.errorhunter.ai.Analysis? = null

    /** 有代理配置时返回真实分析器，否则返回 Mock。 */
    fun analyzer(): QuestionAnalyzer {
        val url = aiSettings.proxyUrl()
        val token = aiSettings.proxyToken()
        return if (!url.isNullOrBlank() && !token.isNullOrBlank()) {
            ProxyQwenAnalyzer(url, token)
        } else {
            mockAnalyzer
        }
    }
}
