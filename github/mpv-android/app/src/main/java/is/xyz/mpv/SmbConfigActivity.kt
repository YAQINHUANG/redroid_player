package `is`.xyz.mpv

import android.os.Bundle
import android.preference.PreferenceManager
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.lifecycleScope
import `is`.xyz.mpv.data.KeystoreCrypto
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
import `is`.xyz.mpv.smb.SmbConfigApplyException
import `is`.xyz.mpv.smb.SmbConfigWriteCoordinator
import `is`.xyz.mpv.smb.SmbPathPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** SMB 根配置：写入 ManualSmbRootDao + Keystore，禁止明文 smb_pass */
class SmbConfigActivity : AppCompatActivity() {

    private lateinit var hostEdit: EditText
    private lateinit var portEdit: EditText
    private lateinit var userEdit: EditText
    private lateinit var passEdit: EditText
    private lateinit var shareEdit: EditText
    private lateinit var subpathEdit: EditText
    private lateinit var nameEdit: EditText
    private lateinit var testBtn: Button
    private lateinit var saveBtn: Button

    private var editRootId: Long = -1L
    private var existingEncryptedPass: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_smb_config)
        val toolbar: Toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setTitle(R.string.smb_config_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        hostEdit = findViewById(R.id.hostEdit)
        portEdit = findViewById(R.id.portEdit)
        userEdit = findViewById(R.id.userEdit)
        passEdit = findViewById(R.id.passEdit)
        shareEdit = findViewById(R.id.shareEdit)
        subpathEdit = findViewById(R.id.subpathEdit)
        nameEdit = findViewById(R.id.nameEdit)
        testBtn = findViewById(R.id.testBtn)
        saveBtn = findViewById(R.id.saveBtn)

        editRootId = intent.getLongExtra(EXTRA_ROOT_ID, -1L)
        if (editRootId > 0) {
            lifecycleScope.launch {
                val root = withContext(Dispatchers.IO) {
                    ManualSmbRootDao(this@SmbConfigActivity).getById(editRootId)
                } ?: return@launch
                hostEdit.setText(root.host)
                portEdit.setText(root.port.toString())
                userEdit.setText(root.user)
                shareEdit.setText(root.share)
                nameEdit.setText(root.displayName)
                existingEncryptedPass = root.encryptedPass
                passEdit.hint = getString(R.string.smb_pass_leave_blank)
                passEdit.setText("")
                subpathEdit.setText(root.subpath)
            }
        } else {
            // 兼容：若 Dao 空且有 legacy SP，预填（不显示密码）
            val prefs = PreferenceManager.getDefaultSharedPreferences(this)
            hostEdit.setText(prefs.getString(KEY_HOST, "") ?: "")
            portEdit.setText(prefs.getInt(KEY_PORT, 445).toString())
            userEdit.setText(prefs.getString(KEY_USER, "") ?: "")
            shareEdit.setText(prefs.getString(KEY_SHARE, "") ?: "")
            passEdit.setText("")
        }

        testBtn.setOnClickListener {
            val host = hostEdit.text.toString().trim()
            val port = portEdit.text.toString().trim().toIntOrNull() ?: 445
            val user = userEdit.text.toString().trim()
            val share = shareEdit.text.toString().trim()
            if (host.isEmpty() || share.isEmpty()) {
                Toast.makeText(this, R.string.smb_err_host_share_required, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            lifecycleScope.launch {
                val pass = resolvePasswordForUse()
                testBtn.isEnabled = false
                testBtn.setText(R.string.smb_testing)
                val ok = withContext(Dispatchers.IO) {
                    MPVLib.smbTestConnection(host, port, user, pass, share)
                }
                // 不把 native 错误原文（可能含敏感）完整暴露；仅失败提示
                testBtn.isEnabled = true
                testBtn.setText(R.string.smb_test_connection)
                if (ok) {
                    Toast.makeText(this@SmbConfigActivity, R.string.smb_test_ok, Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this@SmbConfigActivity, R.string.smb_test_failed, Toast.LENGTH_LONG).show()
                }
            }
        }

        saveBtn.setOnClickListener {
            val host = hostEdit.text.toString().trim()
            val port = portEdit.text.toString().trim().toIntOrNull() ?: 445
            val user = userEdit.text.toString().trim()
            val share = shareEdit.text.toString().trim()
            val subpath = SmbPathPolicy.normalizeSubpath(subpathEdit.text.toString())
            val displayName = nameEdit.text.toString().trim().ifEmpty { host }
            val typedPassword = passEdit.text.toString()
            if (host.isEmpty() || share.isEmpty()) {
                Toast.makeText(this, R.string.smb_err_host_share_required, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (subpath == null) {
                Toast.makeText(this, R.string.smb_err_subpath_invalid, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            lifecycleScope.launch {
                try {
                    val encrypted = withContext(Dispatchers.IO) {
                        val plain = resolvePasswordForSave(typedPassword)
                        if (plain != null) KeystoreCrypto.encrypt(plain) else existingEncryptedPass
                    }
                    val dao = ManualSmbRootDao(this@SmbConfigActivity)
                    withContext(Dispatchers.IO) {
                        val old = if (editRootId > 0) dao.getById(editRootId) else null
                        val root = if (editRootId > 0) {
                            SmbRootEntity(
                                    id = editRootId,
                                    displayName = displayName,
                                    host = host,
                                    port = port,
                                    user = user,
                                    encryptedPass = encrypted,
                                    share = share,
                                    subpath = subpath,
                                    trashRelativePath = old?.trashRelativePath,
                                    trashVerified = old?.trashVerified ?: false,
                                    sortOrder = old?.sortOrder ?: 0
                            )
                        } else {
                            val all = dao.getAll()
                            val order = (all.maxOfOrNull { it.sortOrder } ?: -1) + 1
                            SmbRootEntity(
                                    displayName = displayName,
                                    host = host,
                                    port = port,
                                    user = user,
                                    encryptedPass = encrypted,
                                    share = share,
                                    subpath = subpath,
                                    sortOrder = order
                            )
                        }
                        val plain = resolvePasswordForUse(typedPassword)
                        SmbConfigWriteCoordinator(
                            dao = dao,
                            applyNative = { saved ->
                                MPVLib.smbSetConfig(saved.host, saved.port, saved.user, plain, saved.share)
                                MPVLib.smbAddRoot(
                                    saved.id,
                                    saved.host,
                                    saved.port,
                                    saved.user,
                                    plain,
                                    saved.share,
                                    saved.subpath
                                )
                            },
                            rollbackNative = { previous, savedId ->
                                if (previous == null) {
                                    MPVLib.smbRemoveRoot(savedId)
                                } else {
                                    val previousPass = try {
                                        if (previous.encryptedPass.isBlank()) ""
                                        else KeystoreCrypto.decrypt(previous.encryptedPass)
                                    } catch (_: Exception) {
                                        ""
                                    }
                                    MPVLib.smbSetConfig(
                                        previous.host,
                                        previous.port,
                                        previous.user,
                                        previousPass,
                                        previous.share
                                    )
                                    MPVLib.smbAddRoot(
                                        previous.id,
                                        previous.host,
                                        previous.port,
                                        previous.user,
                                        previousPass,
                                        previous.share,
                                        previous.subpath
                                    )
                                }
                            }
                        ).save(root)
                    }
                    // 清除 legacy 明文键
                    withContext(Dispatchers.IO) {
                        PreferenceManager.getDefaultSharedPreferences(this@SmbConfigActivity)
                            .edit()
                            .remove(KEY_HOST).remove(KEY_PORT).remove(KEY_USER)
                            .remove(KEY_PASS).remove(KEY_SHARE)
                            .commit()
                    }
                    Toast.makeText(this@SmbConfigActivity, R.string.smb_saved, Toast.LENGTH_SHORT).show()
                    finish()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SmbConfigApplyException) {
                    Toast.makeText(
                        this@SmbConfigActivity,
                        R.string.smb_save_failed_native,
                        Toast.LENGTH_LONG
                    ).show()
                } catch (e: LinkageError) {
                    Toast.makeText(
                        this@SmbConfigActivity,
                        R.string.smb_save_failed_native,
                        Toast.LENGTH_LONG
                    ).show()
                } catch (e: Exception) {
                    Toast.makeText(
                        this@SmbConfigActivity,
                        R.string.smb_save_failed_keystore,
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    /** 测试/会话注入用：输入框优先，否则解密已有 */
    private fun resolvePasswordForUse(typed: String = passEdit.text.toString()): String {
        if (typed.isNotEmpty()) return typed
        if (existingEncryptedPass.isBlank()) return ""
        return try {
            KeystoreCrypto.decrypt(existingEncryptedPass)
        } catch (_: Exception) {
            ""
        }
    }

    /** 保存用：有输入则更新；null 表示保留原 encryptedPass */
    private fun resolvePasswordForSave(typed: String = passEdit.text.toString()): String? {
        if (typed.isNotEmpty()) return typed
        if (editRootId > 0 && existingEncryptedPass.isNotBlank()) return null
        return ""
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    companion object {
        const val EXTRA_ROOT_ID = "root_id"
        const val KEY_HOST = "smb_host"
        const val KEY_PORT = "smb_port"
        const val KEY_USER = "smb_user"
        const val KEY_PASS = "smb_pass"
        const val KEY_SHARE = "smb_share"
    }
}
