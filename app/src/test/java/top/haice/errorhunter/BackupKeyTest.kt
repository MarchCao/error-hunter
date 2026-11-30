package top.haice.errorhunter

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import top.haice.errorhunter.platform.pbkdf2Sha256Manual
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 修复 3（小g 裁决 7265618875）：BackupManager 在 API 24/25 的回退路径——
 * 手算 PBKDF2-HmacSHA256 必须与平台 SecretKeyFactory
 * "PBKDF2WithHmacSHA256" 输出逐字节一致（同一参数：210,000 轮、256 位），
 * 否则旧格式备份在 Android 7 上无法解密。JVM 上两者都存在，可直接对照。
 * 真实 API 24 导出/导入由仪器测试 BackupCrypto（MigrationCleanImageTest）
 * 实测：导出与解密在 API 24 上走的就是这条手算路径。
 */
class BackupKeyTest {

    private fun platform(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, 210_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    @Test
    fun manualMatchesPlatformForBackupParameters() {
        val salt = ByteArray(16) { (it * 11 + 5).toByte() }
        // 备份密码可以是任意文本：ASCII 与中文口令都要逐字节一致
        //（平台 PBEKeySpec 与手算实现都按 UTF-8 编码口令）。
        for (password in listOf("correct horse", "备份密码123", "p@ssw0rd!#")) {
            assertArrayEquals(
                "password=$password",
                platform(password, salt),
                pbkdf2Sha256Manual(password.toCharArray(), salt, 210_000, 32),
            )
        }
    }

    @Test
    fun manualKeyDecryptsOldFormatPackage() {
        // 已知旧格式合成包：用平台派生密钥按既有格式
        //（MAGIC + salt + nonce + AES-256-GCM）加密一段明文，模拟 API 26+
        // 旧代码导出的备份；再用手算派生密钥解密，必须得到同一明文。
        val password = "correct horse"
        val salt = ByteArray(16) { (it * 3 + 1).toByte() }
        val nonce = ByteArray(12) { (it * 5 + 2).toByte() }
        val plain = "error-hunter-backup-v1".toByteArray(Charsets.UTF_8)
        val platformKey = SecretKeySpec(platform(password, salt), "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, platformKey, GCMParameterSpec(128, nonce))
        val ct = cipher.doFinal(plain)
        val packaged = "EHB1".toByteArray(Charsets.US_ASCII) + salt + nonce + ct

        // 手算密钥解密（不经过 BackupManager，以隔离 KDF 本身）。
        val manualKey = SecretKeySpec(
            pbkdf2Sha256Manual(password.toCharArray(), salt, 210_000, 32), "AES",
        )
        val decipher = Cipher.getInstance("AES/GCM/NoPadding")
        decipher.init(Cipher.DECRYPT_MODE, manualKey, GCMParameterSpec(128, nonce))
        val decrypted = decipher.doFinal(packaged.copyOfRange(32, packaged.size))
        assertEquals("error-hunter-backup-v1", String(decrypted, Charsets.UTF_8))
    }
}
