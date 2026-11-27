package top.haice.errorhunter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import top.haice.errorhunter.ai.Analysis
import top.haice.errorhunter.ai.AnalyzeImage
import top.haice.errorhunter.ai.AnalyzeRequest
import top.haice.errorhunter.ai.CandidateNode
import top.haice.errorhunter.ai.MockAnalyzer
import top.haice.errorhunter.data.local.ChildEntity
import top.haice.errorhunter.data.local.ReviewStateEntity
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.UUID

/** 仪器测试共用种子：操作真实 Room/仓库/文件，不用 Mock 界面替身。 */

fun targetContext(): Context = InstrumentationRegistry.getInstrumentation().targetContext

fun container(): AppContainer =
    (targetContext().applicationContext as ErrorHunterApp).container

/** 每个用例前清库、重建知识树、关闭 Mock 与 PIN、清除代理配置，保证用例独立。 */
fun resetAppState() = runBlocking {
    val c = container()
    c.database.clearAllTables()
    c.repository.seedKnowledgeTree(targetContext())
    c.aiSettings.clear()
    c.aiSettings.setMockEnabled(false)
    c.pinStore.setPinEnabled(false)
}

fun seedChild(nickname: String = "测试孩子"): ChildEntity = runBlocking {
    container().repository.createChild(nickname, 5, "PEP_PROVISIONAL")
}

/** 固定小数除法示例分析（设计书 §4.3）：3.6 ÷ 0.4 = 9，节点 M_DEC_DIV_02。 */
fun mockAnalysis(): Analysis = runBlocking {
    MockAnalyzer().analyze(
        AnalyzeRequest(
            requestId = UUID.randomUUID().toString(),
            knowledgeTreeVersion = "math-g5-v1",
            images = listOf(AnalyzeImage("original", "image/jpeg", "aGVsbG8=")),
            candidateNodes = listOf(CandidateNode("M_DEC_DIV_02", "除数是小数的小数除法")),
        ),
    ).getOrThrow().analysis
}

/** 生成一张带题干文字的 JPEG（合成用例，不用真实作业照片）。 */
fun jpegBytes(text: String = "3.6 ÷ 0.4 = ?"): ByteArray {
    val bmp = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.WHITE)
    val paint = Paint().apply { color = Color.BLACK; textSize = 40f }
    canvas.drawText(text, 20f, 100f, paint)
    return ByteArrayOutputStream().use { out ->
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        out.toByteArray()
    }
}

/** 建草稿并确认，返回 questionId。默认用固定小数除法分析。 */
fun seedConfirmedQuestion(
    childId: String,
    stem: String = "计算：3.6 ÷ 0.4",
    analysis: Analysis = mockAnalysis(),
): String = runBlocking {
    val repo = container().repository
    val draft = repo.createDraft(
        childId, "", "UNKNOWN", null, null,
        emptyList(), emptyList(), "0.9", "3.6 ÷ 4 = 0.9", "manual",
    )
    repo.confirmQuestion(
        draft.id, stem, "NUMERIC", analysis.correctAnswer,
        analysis.solutionSteps, analysis.primaryNodeId, analysis, null,
    )
    draft.id
}

/** 把某题的复习态改为“今天到期”（覆盖确认时默认的次日到期）。 */
fun makeDueToday(questionId: String) = runBlocking {
    val today = LocalDate.now().toString()
    container().database.reviewStateDao().insert(
        ReviewStateEntity(questionId, today, 0, today, "DUE", null, 1),
    )
}

/** 在模拟器上执行 shell 命令（如 pm grant/revoke）。 */
fun shell(cmd: String) {
    InstrumentationRegistry.getInstrumentation().uiAutomation
        .executeShellCommand(cmd).close()
}
