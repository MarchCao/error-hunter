package top.haice.errorhunter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.Manifest
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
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

/** 经 FileStore.processBytes() 把合成图存进私有目录（与相册导入走同一条
 * 处理链：解码 → 去 EXIF → 重编码），返回相对路径，供测试写进
 * container.testCaptureSeedPath，让 CaptureScreen 直接加载预览。 */
fun seedCaptureImage(text: String = "3.6 ÷ 0.4 = ?"): String = runBlocking {
    container().fileStore.processBytes(jpegBytes(text), "orig-test-${UUID.randomUUID()}.jpg").relativePath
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

/** 在模拟器上执行 shell 命令（如 pm grant/revoke），阻塞到命令执行完。
 *
 * 旧版只 close() 了返回的 ParcelFileDescriptor——executeShellCommand
 * 是异步的，close 不等命令完成。run 46114832076/46119061844 的
 * permissionDenied 由此崩溃：launchHome 先把应用启动起来，随后
 * force-stop/revoke 才落地、杀掉刚启动的活进程，runner 报
 * Process crashed（logcat 时间线为证：MainActivity 已 RESUMED，
 * force-stop 才执行）。读到 EOF 才是真等完。
 * 返回命令的 stdout（供调用方核查：pm grant 失败时会在这里打印
 * "Operation not allowed ..." 而不是抛错——run 46130708257 里
 * pm grant 已执行但权限仍未授予，输出被丢掉导致无法定性）。 */
fun shell(cmd: String): String {
    return InstrumentationRegistry.getInstrumentation().uiAutomation
        .executeShellCommand(cmd).use { pfd ->
            ParcelFileDescriptor.AutoCloseInputStream(pfd).readBytes()
                .toString(Charsets.UTF_8)
        }
}

/** 向当前获得焦点的窗口按返回键（系统相机/权限弹窗/相册选择器在前台时用）。
 *
 * 应用 Activity 处于 paused 时，Espresso.pressBack() 与
 * pressBackUnconditionally() 都会抛 NoActivityResumedException
 *（run 46119061844：后者在 A01:103 仍抛此错）；sendKeyDownUpSync
 * 需要 INJECT_EVENTS 权限、测试进程没有（run 46125330942：
 * SecurityException）。UiDevice 经 UiAutomation 注入，不需要该权限。 */
fun pressSystemBack() {
    UiDevice.getInstance(
        InstrumentationRegistry.getInstrumentation(),
    ).pressBack()
}

/** 是否在模拟器上（Build 指纹/型号含 generic/sdk）。 */
fun isEmulator(): Boolean {
    val fp = android.os.Build.FINGERPRINT ?: ""
    val model = android.os.Build.MODEL ?: ""
    return fp.contains("generic", ignoreCase = true) ||
        model.contains("sdk", ignoreCase = true) ||
        model.contains("Emulator", ignoreCase = true)
}

/** 等前台切出本应用（系统相机真正打开）再按返回键。
 *
 * run 46139523086 定案：等“已取消拍照。”15 秒超时，语义树快照报
 * No compose hierarchies——按返回键 15 秒后应用仍未恢复。最可能
 * 的原因是 TCG 下系统相机启动慢：点拍照后固定睡 8 秒就按返回，
 * 键可能落在了还没切走的本应用上（或相机还没打开），相机随后才
 * 打开并一直盖在前台，回调永远等不到。先轮询前台包名，确认已切
 * 出本应用再按返回键；20 秒都没切走就报当前包名、不盲等。 */
fun waitForForegroundSwitch(timeoutMs: Long = 20_000): String {
    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    val own = targetContext().packageName
    val start = System.currentTimeMillis()
    while (System.currentTimeMillis() - start < timeoutMs) {
        val current = device.currentPackageName
        if (current != null && current != own) return current
        Thread.sleep(500)
    }
    throw AssertionError(
        "等前台切出本应用 ${timeoutMs}ms 超时，当前前台包仍是：${device.currentPackageName}",
    )
}

/** 直接授予 CAMERA（shell pm grant + 显式核查）。
 *
 * 注意：UiAutomation.grantRuntimePermission 是 API 26 才有的，
 * API 24 上调用直接抛 NoSuchMethodError（run 46132967375，
 * 我方错误：没核 API 级别就用了）。只能走 shell pm grant，
 * 并用 PackageManager.checkPermission 核查、把 pm 的输出打进
 * 失败信息，否则 grant 失败仍是黑盒（run 46130708257）。 */
fun grantCameraPermission(): String {
    dismissLeftoverPermissionDialog()
    val out = shell(
        "pm grant ${targetContext().packageName} ${Manifest.permission.CAMERA}",
    )
    if (!isCameraGranted()) {
        throw AssertionError(
            "pm grant 执行后 CAMERA 仍未授予，pm 输出：${out.ifBlank { "<空>" }}",
        )
    }
    return out
}

/** 点系统权限弹窗的“拒绝”按钮（不要用返回键）。
 *
 * run 46130708257：UiDevice.pressBack() 在弹窗前超时
 *（InteractionController Timed out waiting 1000ms），弹窗没关，
 * 应用 Activity 处于 paused，断言报 No compose hierarchies。
 * 点“拒绝”按钮是确定性操作。resourceId 与语言无关；文本作兜底。 */
fun denyPermissionDialog() {
    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    val deny = device.wait(
        Until.findObject(
            By.res("com.android.packageinstaller:id/permission_deny_button"),
        ),
        5_000,
    ) ?: device.wait(Until.findObject(By.text("DENY")), 2_000)
        ?: device.wait(Until.findObject(By.text("拒绝")), 2_000)
        ?: throw AssertionError("系统权限弹窗未出现或找不到“拒绝”按钮")
    deny.click()
}

/** 若有上个用例遗留的权限弹窗，先点“拒绝”关掉（不抛错）。
 *
 * 上个用例的弹窗没关时，它会盖在新启动的 Activity 上面；本用例
 * 随后 pm grant 再请求权限，系统可能直接复用旧弹窗而不是按已
 * 授予处理——run 46130708257 里 pm grant 已执行、弹窗仍出现，
 * 旧弹窗未关是头号嫌疑。 */
fun dismissLeftoverPermissionDialog() {
    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    val deny = device.wait(
        Until.findObject(
            By.res("com.android.packageinstaller:id/permission_deny_button"),
        ),
        2_000,
    ) ?: device.wait(Until.findObject(By.text("DENY")), 1_000)
        ?: device.wait(Until.findObject(By.text("拒绝")), 1_000)
        ?: return
    deny.click()
    Thread.sleep(500)
}

/** 核查 CAMERA 是否已授予目标包（最多等 5 秒）：pm grant 失败时
 * 不抛错、只打印输出，所以必须显式核查，否则下轮还是不知道 grant
 * 到底生效没有。 */
fun isCameraGranted(): Boolean {
    val pm = targetContext().packageManager
    val deadline = System.currentTimeMillis() + 5_000
    while (System.currentTimeMillis() < deadline) {
        if (pm.checkPermission(
                Manifest.permission.CAMERA,
                targetContext().packageName,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return true
        Thread.sleep(500)
    }
    return false
}
