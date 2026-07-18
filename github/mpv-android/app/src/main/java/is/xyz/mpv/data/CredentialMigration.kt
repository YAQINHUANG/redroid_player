package `is`.xyz.mpv.data

import `is`.xyz.mpv.data.entity.SmbRootEntity

/**
 * P0 明文 SharedPreferences 凭证 → Keystore 加密迁移（V2 三路径）
 *
 * - Migrated: Keystore 可用，加密后写入 Room，清除 P0 明文 SP
 * - SessionOnly: Keystore 不可用，不写入 Room，不清除 SP（下次启动重试），凭证仅会话内保存
 * - NoP0Credential: 无 P0 凭证，无操作
 */
class CredentialMigration(
    private val p0Prefs: MutableMap<String, Any?>,
    private val encryptor: Encryptor
) {
    sealed class Result {
        data class Migrated(val roots: List<SmbRootEntity>) : Result()
        data class SessionOnly(
            val host: String, val port: Int, val user: String,
            val pass: String, val share: String
        ) : Result()
        object NoP0Credential : Result()
    }

    fun migrate(): Result {
        val host = p0Prefs["smb_host"] as? String ?: return Result.NoP0Credential
        val pass = p0Prefs["smb_pass"] as? String ?: ""
        val port = (p0Prefs["smb_port"] as? Int) ?: 445
        val user = p0Prefs["smb_user"] as? String ?: ""
        val share = p0Prefs["smb_share"] as? String ?: ""

        // V2: Keystore 不可用时返回 SessionOnly，不写入 Room，不回退明文
        val encryptedPass = try {
            encryptor.encrypt(pass)
        } catch (e: Exception) {
            // 不清除 P0 prefs（会话内仍需使用），不写入 Room
            return Result.SessionOnly(host, port, user, pass, share)
        }

        val root = SmbRootEntity(
            displayName = host, host = host, port = port,
            user = user, encryptedPass = encryptedPass,
            share = share, subpath = ""
        )
        // 清除明文
        listOf("smb_host", "smb_port", "smb_user", "smb_pass", "smb_share").forEach { p0Prefs.remove(it) }
        return Result.Migrated(listOf(root))
    }
}
