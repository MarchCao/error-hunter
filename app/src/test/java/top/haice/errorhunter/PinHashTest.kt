package top.haice.errorhunter

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import top.haice.errorhunter.platform.pbkdf2Sha256Manual
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PinStore 在 API 24/25 的回退路径：手算 PBKDF2-HmacSHA256 必须与平台
 * SecretKeyFactory "PBKDF2WithHmacSHA256" 输出逐字节一致（同一参数），
 * 否则已设 PIN 在旧设备上无法验证。JVM 上两者都存在，可直接对照。
 */
class PinHashTest {

    private fun platform(pin: String, salt: ByteArray, iterations: Int, dkLen: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, dkLen * 8)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    @Test
    fun manualMatchesPlatformForPinLengths() {
        val salt = ByteArray(16) { (it * 7 + 3).toByte() }
        for (pin in listOf("1234", "000000", "98765")) {
            assertArrayEquals(
                "pin=$pin",
                platform(pin, salt, 120_000, 32),
                pbkdf2Sha256Manual(pin.toCharArray(), salt, 120_000, 32),
            )
        }
    }

    @Test
    fun manualMatchesPlatformForShortIterationCounts() {
        val salt = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        for (iterations in listOf(1, 2, 100)) {
            assertArrayEquals(
                "iterations=$iterations",
                platform("1234", salt, iterations, 32),
                pbkdf2Sha256Manual("1234".toCharArray(), salt, iterations, 32),
            )
        }
    }

    @Test
    fun manualOutputLengthIsTruncatedToDkLen() {
        val out = pbkdf2Sha256Manual("1234".toCharArray(), byteArrayOf(9, 8, 7), 10, 20)
        assertEquals(20, out.size)
        assertArrayEquals(
            platform("1234", byteArrayOf(9, 8, 7), 10, 20),
            out,
        )
    }
}
