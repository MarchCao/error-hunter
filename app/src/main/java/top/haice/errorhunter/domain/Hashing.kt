package top.haice.errorhunter.domain

import java.security.MessageDigest

object Hashing {
    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /**
     * 标准化题干 hash（设计书 §4.1）：只做空白归一化，
     * 不删除负号、小数点、单位、分数符号等数学信息。
     */
    fun stemHash(stemText: String): String {
        val normalized = stemText.trim()
            .replace(Regex("\\s+"), " ")
        return sha256Hex(normalized.toByteArray(Charsets.UTF_8))
    }
}
