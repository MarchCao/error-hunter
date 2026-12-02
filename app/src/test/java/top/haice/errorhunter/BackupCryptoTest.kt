package top.haice.errorhunter

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.haice.errorhunter.data.local.ChildEntity
import top.haice.errorhunter.platform.BackupManager

/** 设计书 §9：备份 AES-256-GCM 加密、manifest hash 核验、错密码/损坏拒绝。 */
class BackupCryptoTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun snapshot() = BackupManager.Snapshot(
        children = listOf(ChildEntity("c1", "小满", 5, "PEP_PROVISIONAL", 1L)),
        questions = emptyList(), attempts = emptyList(),
        errorSummaries = emptyList(), reviewStates = emptyList(), reviewHistory = emptyList(),
        textbooks = emptyList(), textbookChapters = emptyList(), textbookMappings = emptyList(),
    )

    @Test fun `export then decrypt roundtrip`() {
        val mgr = BackupManager(null)
        val encrypted = mgr.exportFromSnapshot("correct horse", "math-g5-v1", snapshot())
        val dataJson = mgr.decryptAndVerify("correct horse", encrypted).getOrThrow().dataJson
        val restored = json.decodeFromString(BackupManager.Snapshot.serializer(), dataJson)
        assertEquals(1, restored.children.size)
        assertEquals("小满", restored.children[0].nickname)
    }

    @Test fun `wrong password rejected`() {
        val mgr = BackupManager(null)
        val encrypted = mgr.exportFromSnapshot("correct horse", "math-g5-v1", snapshot())
        assertTrue(mgr.decryptAndVerify("wrong password", encrypted).isFailure)
    }

    @Test fun `tampered bytes rejected`() {
        val mgr = BackupManager(null)
        val encrypted = mgr.exportFromSnapshot("correct horse", "math-g5-v1", snapshot())
        val tampered = encrypted.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0xFF).toByte() }
        assertTrue(mgr.decryptAndVerify("correct horse", tampered).isFailure)
    }

    @Test fun `non backup file rejected`() {
        val mgr = BackupManager(null)
        assertTrue(mgr.decryptAndVerify("pw", "not a backup".toByteArray()).isFailure)
    }
}
