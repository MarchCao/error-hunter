package top.haice.errorhunter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import top.haice.errorhunter.domain.Hashing

/** 设计书 §4.1：SHA-256 判重；题干 hash 不删除数学符号。 */
class HashingTest {
    @Test fun `sha256 known vector`() {
        assertEquals(
            "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08",
            Hashing.sha256Hex("test".toByteArray(Charsets.UTF_8)),
        )
    }

    @Test fun `stem hash preserves math symbols`() {
        // 负号/小数点/单位不同 → 不同 hash；空白差异 → 同 hash
        assertNotEquals(Hashing.stemHash("计算：3.6 ÷ 0.4"), Hashing.stemHash("计算：3.6 ÷ 0.5"))
        assertNotEquals(Hashing.stemHash("−5 + 3 = ?"), Hashing.stemHash("5 + 3 = ?"))
        assertEquals(Hashing.stemHash("  计算：3.6 ÷ 0.4 "), Hashing.stemHash("计算：3.6 ÷ 0.4"))
    }
}
