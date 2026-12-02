package top.haice.errorhunter.platform

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 手算 PBKDF2-HmacSHA256（RFC 2898），与平台 SecretKeyFactory
 * "PBKDF2WithHmacSHA256" 输出逐字节一致。仅供 API 24/25 回退（平台无该
 * 算法）；Mac/HmacSHA256 全 API 可用。PIN 为纯数字，UTF-8 编码与平台
 * 实现的口令字节一致。PinHashTest 在 JVM 上逐字节对照两者。
 */
internal fun pbkdf2Sha256Manual(
    password: CharArray,
    salt: ByteArray,
    iterations: Int,
    dkLenBytes: Int,
): ByteArray {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(String(password).toByteArray(Charsets.UTF_8), "HmacSHA256"))
    val hLen = 32
    val blocks = (dkLenBytes + hLen - 1) / hLen
    val out = ByteArray(blocks * hLen)
    for (block in 1..blocks) {
        mac.reset()
        mac.update(salt)
        mac.update(
            byteArrayOf(
                (block ushr 24).toByte(), (block ushr 16).toByte(),
                (block ushr 8).toByte(), block.toByte(),
            ),
        )
        var u = mac.doFinal()
        val t = u.copyOf()
        for (i in 2..iterations) {
            u = mac.doFinal(u)
            for (j in t.indices) t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
        }
        t.copyInto(out, (block - 1) * hLen)
    }
    return out.copyOf(dkLenBytes)
}

/**
 * 家长 PIN（设计书 §6/§9）：PBKDF2-HmacSHA256 加盐哈希存 EncryptedSharedPreferences，不存明文。
 * PIN 仅为家庭角色隔离，不宣称防御设备管理员。连续 5 次输错锁定 30 秒（初始参数）。
 */
class PinStore(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context.applicationContext,
        "pin_prefs",
        MasterKey.Builder(context.applicationContext).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    fun isPinSet(): Boolean = prefs.contains(KEY_HASH)

    /**
     * V0.2：PIN 改为可选儿童保护功能，默认关闭。
     * 关闭时不阻碍启动与使用；已设置的 PIN 哈希保留（迁移不丢失），重新开启后继续有效。
     */
    fun isPinEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false)
    fun setPinEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    /** 只有“已设置且已开启”时才需要验证。 */
    fun isPinRequired(): Boolean = isPinEnabled() && isPinSet()

    /** @return true=设置成功；PIN 须为 4~6 位数字 */
    fun setPin(pin: String): Boolean {
        if (!pin.matches(Regex("\\d{4,6}"))) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString(KEY_HASH, hash(pin, salt))
            .putString(KEY_SALT, salt.joinToString("") { "%02x".format(it) })
            .putInt(KEY_FAILS, 0)
            .putLong(KEY_LOCK_UNTIL, 0L)
            .apply()
        return true
    }

    /** @return VerifyResult：OK / WRONG / LOCKED（剩余毫秒） / NOT_SET */
    fun verify(pin: String): VerifyResult {
        if (!isPinSet()) return VerifyResult.NOT_SET
        val now = System.currentTimeMillis()
        val lockUntil = prefs.getLong(KEY_LOCK_UNTIL, 0L)
        if (now < lockUntil) return VerifyResult.Locked(lockUntil - now)
        val saltHex = prefs.getString(KEY_SALT, null) ?: return VerifyResult.NOT_SET
        val salt = saltHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val ok = MessageDigest.isEqual(
            hash(pin, salt).toByteArray(Charsets.UTF_8),
            (prefs.getString(KEY_HASH, null) ?: "").toByteArray(Charsets.UTF_8),
        )
        return if (ok) {
            prefs.edit().putInt(KEY_FAILS, 0).apply()
            VerifyResult.OK
        } else {
            val fails = prefs.getInt(KEY_FAILS, 0) + 1
            val edit = prefs.edit().putInt(KEY_FAILS, fails)
            if (fails >= MAX_FAILS) {
                edit.putLong(KEY_LOCK_UNTIL, now + LOCK_MS).putInt(KEY_FAILS, 0)
            }
            edit.apply()
            VerifyResult.Wrong(fails)
        }
    }

    private fun hash(pin: String, salt: ByteArray): String {
        val dk = try {
            val spec = javax.crypto.spec.PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
            javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
        } catch (e: java.security.NoSuchAlgorithmException) {
            // API 24/25 没有 PBKDF2 SecretKeyFactory（API 26 才引入）：
            // run 46119061844 在 API 24 上 setPin 直接抛此错。用 Mac 手算
            // 同一 PBKDF2-HmacSHA256（参数相同，输出逐字节一致），已设 PIN
            // 仍可验证。见 PinHashTest。
            pbkdf2Sha256Manual(pin.toCharArray(), salt, 120_000, 32)
        }
        return dk.joinToString("") { "%02x".format(it) }
    }

    sealed interface VerifyResult {
        data object OK : VerifyResult
        data class Wrong(val fails: Int) : VerifyResult
        data class Locked(val remainingMs: Long) : VerifyResult
        data object NOT_SET : VerifyResult
    }

    companion object {
        const val MAX_FAILS = 5
        const val LOCK_MS = 30_000L
        private const val KEY_HASH = "pin_hash"
        private const val KEY_SALT = "pin_salt"
        private const val KEY_FAILS = "pin_fails"
        private const val KEY_LOCK_UNTIL = "pin_lock_until"
        private const val KEY_ENABLED = "pin_enabled"
    }
}
