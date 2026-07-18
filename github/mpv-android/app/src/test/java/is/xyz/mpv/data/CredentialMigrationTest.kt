package `is`.xyz.mpv.data

import org.junit.Test
import org.junit.Assert.*

// V2: 测试用 fake Encryptor，避免依赖 AndroidKeystore
class FakeEncryptor(private val available: Boolean = true) : Encryptor {
    override fun encrypt(plain: String): String {
        if (!available) throw EncryptorUnavailableException(RuntimeException("fake unavailable"))
        return "FAKE_ENC_${plain}"  // 测试用伪加密，非真实加密
    }
    override fun decrypt(cipherBase64: String): String {
        if (!available) throw EncryptorUnavailableException(RuntimeException("fake unavailable"))
        return cipherBase64.removePrefix("FAKE_ENC_")
    }
}

class CredentialMigrationTest {
    @Test
    fun `Migrated路径_Keystore可用时迁移并清除明文SP`() {
        val fakeP0Prefs = mutableMapOf<String, Any?>(
            "smb_host" to "192.168.1.50", "smb_port" to 445,
            "smb_user" to "nasuser", "smb_pass" to "secret123", "smb_share" to "media")
        val migration = CredentialMigration(fakeP0Prefs, FakeEncryptor(available = true))
        val result = migration.migrate()
        // 断言：Migrated 结果
        assertTrue(result is CredentialMigration.Result.Migrated)
        val roots = (result as CredentialMigration.Result.Migrated).roots
        // 断言：迁移后 P0 prefs 无明文密码
        assertFalse(fakeP0Prefs.containsKey("smb_pass"))
        assertFalse(fakeP0Prefs.containsKey("smb_host"))
        // 断言：产生 1 个根
        assertEquals(1, roots.size)
        assertEquals("192.168.1.50", roots[0].host)
        // 密码已加密（非明文）
        assertNotEquals("secret123", roots[0].encryptedPass)
    }

    @Test
    fun `SessionOnly路径_Keystore不可用时不写入Room且不清除SP`() {
        val fakeP0Prefs = mutableMapOf<String, Any?>(
            "smb_host" to "192.168.1.50", "smb_port" to 445,
            "smb_user" to "nasuser", "smb_pass" to "secret123", "smb_share" to "media")
        val migration = CredentialMigration(fakeP0Prefs, FakeEncryptor(available = false))
        val result = migration.migrate()
        // 断言：SessionOnly 结果（不写入 Room）
        assertTrue(result is CredentialMigration.Result.SessionOnly)
        // 断言：P0 SP 保留（下次启动重试）
        assertTrue(fakeP0Prefs.containsKey("smb_pass"))
        assertEquals("secret123", fakeP0Prefs["smb_pass"])
    }

    @Test
    fun `NoP0Credential路径_无P0凭证时不迁移`() {
        val migration = CredentialMigration(mutableMapOf(), FakeEncryptor())
        val result = migration.migrate()
        assertTrue(result is CredentialMigration.Result.NoP0Credential)
    }
}
