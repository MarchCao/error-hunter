package top.haice.errorhunter.platform

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 备份/恢复（设计书 §9，M4）：版本化归档 manifest（格式/数据库/知识树版本、各文件 SHA-256）
 * + JSON 逻辑导出 + AES-256-GCM 密码保护（PBKDF2 派生，参数写入格式）。
 * 严禁自创密码学、明文 ZIP 或弱 ZipCrypto。备份不含 PIN、API/代理令牌。
 * 恢复先到临时区核验，失败保留原库；首版仅完整替换。
 */
class BackupManager(@Suppress("UNUSED_PARAMETER") context: Context?) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    @Serializable
    data class Manifest(
        val formatVersion: Int = 1,
        val dbVersion: Int = 1,
        val treeVersion: String,
        val exportedAt: Long,
        val childCount: Int,
        val questionCount: Int,
        val files: Map<String, String>, // 相对路径 -> SHA-256
    )

    /** 导出加密备份字节；调用方负责经 SAF 写入用户选定位置。快照由 Repository 提供。 */
    /** 完整逻辑快照：全部实体 + 主外键；恢复时完整替换本地数据。 */
    @Serializable
    data class Snapshot(
        val children: List<top.haice.errorhunter.data.local.ChildEntity>,
        val questions: List<top.haice.errorhunter.data.local.QuestionEntity>,
        val attempts: List<top.haice.errorhunter.data.local.QuestionAttemptEntity>,
        val errorSummaries: List<top.haice.errorhunter.data.local.ErrorSummaryEntity>,
        val reviewStates: List<top.haice.errorhunter.data.local.ReviewStateEntity>,
        val reviewHistory: List<top.haice.errorhunter.data.local.ReviewHistoryEntity>,
        val textbooks: List<top.haice.errorhunter.data.local.TextbookEntity> = emptyList(),
        val textbookChapters: List<top.haice.errorhunter.data.local.TextbookChapterEntity> = emptyList(),
        val textbookMappings: List<top.haice.errorhunter.data.local.TextbookMappingEntity> = emptyList(),
        /**
         * 修复 2（小g 裁决 7265618875）：快照自带知识节点。旧格式备份没有这
         * 两个字段（解码时取默认值：节点为空、版本 math-g5-v1），恢复时按
         * treeVersion 从内置资产重建知识树，再验证引用。
         */
        val knowledgeNodes: List<top.haice.errorhunter.data.local.KnowledgeNodeEntity> = emptyList(),
        val treeVersion: String = "math-g5-v1",
    )

    fun exportFromSnapshot(password: String, treeVersion: String, snapshot: Snapshot): ByteArray {
        val dataJson = json.encodeToString(snapshot)
        val manifest = Manifest(
            treeVersion = treeVersion,
            exportedAt = System.currentTimeMillis(),
            childCount = snapshot.children.size,
            questionCount = snapshot.questions.size,
            files = mapOf("data.json" to top.haice.errorhunter.domain.Hashing.sha256Hex(dataJson.toByteArray(Charsets.UTF_8))),
        )
        val zipBytes = ByteArrayOutputStream().also { bos ->
            ZipOutputStream(bos).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(json.encodeToString(manifest).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("data.json"))
                zip.write(dataJson.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }.toByteArray()
        return encrypt(password, zipBytes)
    }

    /** 解密核验通过的备份：清单（版本、文件 hash）+ 快照 JSON 字符串。 */
    data class VerifiedBackup(
        val manifest: Manifest,
        val dataJson: String,
    )

    /** 解密并核验 manifest/data hash；返回清单与快照 JSON（调用方确认后替换本地数据）。 */
    fun decryptAndVerify(password: String, encrypted: ByteArray): Result<VerifiedBackup> = runCatching {
        val zipBytes = decrypt(password, encrypted)
        var manifest: Manifest? = null
        var data: String? = null
        ZipInputStream(zipBytes.inputStream()).use { zip ->
            var entry = zip.nextEntry
            var count = 0
            while (entry != null) {
                require(++count <= 100) { "归档条目过多" }
                require(!entry.name.contains("..") && !entry.name.startsWith("/")) { "非法归档路径：${entry.name}" }
                val bytes = zip.readBytes()
                require(bytes.size <= 100 * 1024 * 1024) { "归档条目过大：${entry.name}" }
                when (entry.name) {
                    "manifest.json" -> manifest = json.decodeFromString(Manifest.serializer(), String(bytes, Charsets.UTF_8))
                    "data.json" -> data = String(bytes, Charsets.UTF_8)
                }
                entry = zip.nextEntry
            }
        }
        val m = manifest ?: throw IllegalStateException("缺少 manifest.json")
        val d = data ?: throw IllegalStateException("缺少 data.json")
        require(m.formatVersion == 1) { "不支持的备份格式版本：${m.formatVersion}" }
        val expect = m.files["data.json"] ?: throw IllegalStateException("manifest 缺少 data.json hash")
        val actual = top.haice.errorhunter.domain.Hashing.sha256Hex(d.toByteArray(Charsets.UTF_8))
        require(expect == actual) { "data.json 校验失败" }
        VerifiedBackup(m, d)
    }

    /**
     * 修复 3（小g 裁决 7265618875）：API 24/25 没有 PBKDF2 SecretKeyFactory
     * （API 26 才引入），直接调会抛 NoSuchAlgorithmException，备份导出与
     * 导入在 Android 7 上即失败。先试平台实现，缺失时复用 PinStore 的
     * Mac 手算 PBKDF2-HmacSHA256（同一算法、同一参数：210,000 轮、256 位，
     * 输出逐字节一致，见 BackupKeyTest）。备份格式（MAGIC+salt+nonce+GCM）
     * 与参数不变，旧格式包仍可解密。
     */
    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val bytes = try {
            val spec = PBEKeySpec(password.toCharArray(), salt, 210_000, 256)
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } catch (e: java.security.NoSuchAlgorithmException) {
            pbkdf2Sha256Manual(password.toCharArray(), salt, 210_000, 32)
        }
        return SecretKeySpec(bytes, "AES")
    }

    /** 格式：MAGIC(4) + salt(16) + nonce(12) + ciphertext(GCM tag 128bit)。 */
    private fun encrypt(password: String, plain: ByteArray): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt), GCMParameterSpec(128, nonce))
        val ct = cipher.doFinal(plain)
        return "EHB1".toByteArray(Charsets.US_ASCII) + salt + nonce + ct
    }

    private fun decrypt(password: String, encrypted: ByteArray): ByteArray {
        require(encrypted.size > 32 && String(encrypted.copyOfRange(0, 4), Charsets.US_ASCII) == "EHB1") {
            "不是有效的错题猎人备份文件"
        }
        val salt = encrypted.copyOfRange(4, 20)
        val nonce = encrypted.copyOfRange(20, 32)
        val ct = encrypted.copyOfRange(32, encrypted.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt), GCMParameterSpec(128, nonce))
        return cipher.doFinal(ct)
    }
}
