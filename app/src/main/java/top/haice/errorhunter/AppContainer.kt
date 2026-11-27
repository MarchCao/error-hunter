package top.haice.errorhunter

import android.content.Context
import top.haice.errorhunter.ai.AiConnectionChecker
import top.haice.errorhunter.ai.MockAnalyzer
import top.haice.errorhunter.ai.MockTocRecognizer
import top.haice.errorhunter.ai.ProxyQwenAnalyzer
import top.haice.errorhunter.ai.QuestionAnalyzer
import top.haice.errorhunter.ai.TocRecognizer
import top.haice.errorhunter.platform.AnalyzerChoice
import top.haice.errorhunter.platform.selectAnalyzer
import top.haice.errorhunter.data.local.AppDatabase
import top.haice.errorhunter.data.repository.ErrorHunterRepository
import top.haice.errorhunter.platform.AiSettingsStore
import top.haice.errorhunter.platform.BackupManager
import top.haice.errorhunter.platform.FileStore
import top.haice.errorhunter.platform.PdfExporter
import top.haice.errorhunter.platform.PinStore
import top.haice.errorhunter.platform.TextbookStore

/**
 * 手动 DI 容器（设计书 §2：不使用 Hilt）。
 *
 * V0.2：正式版本禁止自动使用 MockAnalyzer。
 * analyzer() 返回 null = 未配置 AI（仅手动录入），调用方必须明确提示用户；
 * Mock 只在 AiSettingsStore 显式开启的测试开关后可用，且结果打标 source=mock。
 * 分析结果按 question_id 持久化（analysis_result 表），不再有 lastAnalysis 全局临时变量。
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
    val aiConnectionChecker: AiConnectionChecker = AiConnectionChecker()

    /** 当前 AI 选择：REAL / MOCK / NONE（纯函数 selectAnalyzer 的结果）。 */
    fun analyzerChoice(): AnalyzerChoice =
        selectAnalyzer(aiSettings.isAiConfigured(), aiSettings.isMockEnabled())

    /** 有真实代理返回真实分析器；仅测试开关开启时返回 Mock；否则返回 null（无 AI，仅手动录入）。 */
    fun analyzer(): QuestionAnalyzer? = when (analyzerChoice()) {
        AnalyzerChoice.REAL -> ProxyQwenAnalyzer(aiSettings.proxyUrl()!!, aiSettings.proxyToken()!!)
        AnalyzerChoice.MOCK -> mockAnalyzer
        AnalyzerChoice.NONE -> null
    }
}
