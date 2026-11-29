package `is`.xyz.mpv

import android.content.Context
import android.content.SharedPreferences
import android.preference.PreferenceManager
import android.util.AttributeSet
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import `is`.xyz.mpv.smb.SmbConfigRuntimeGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Contains only the essential code needed to get a picture on the screen

abstract class BaseMPVView(context: Context, attrs: AttributeSet) : SurfaceView(context, attrs), SurfaceHolder.Callback {
    @Volatile
    private var destroyed = false

    private var voInUse: String = "gpu"

    private val surfaceLifecycle = SurfaceLifecycleCoordinator(
        object : SurfaceLifecycleCoordinator.Operations {
            override fun observeProperties() = this@BaseMPVView.observeProperties()

            override fun addCallback() = holder.addCallback(this@BaseMPVView)

            override fun attachSurface() {
                Log.w(TAG, "attaching surface")
                MPVLib.attachSurface(holder.surface)
            }

            override fun setSurfaceSize(width: Int, height: Int) {
                MPVLib.setPropertyString("android-surface-size", "${width}x$height")
            }

            override fun enableForceWindow() {
                MPVLib.setOptionString("force-window", "yes")
            }

            override fun disableForceWindow() {
                MPVLib.setPropertyString("force-window", "no")
            }

            override fun loadFile(path: String) {
                MPVLib.command(arrayOf("loadfile", path))
            }

            override fun setVo(vo: String) {
                MPVLib.setPropertyString("vo", vo)
            }

            override fun restoreVo() {
                MPVLib.setPropertyString("vo", voInUse)
            }

            override fun detachSurface() {
                Log.w(TAG, "detaching surface")
                MPVLib.detachSurface()
            }
        }
    )

    /**
     * Initialize libmpv.
     *
     * Call this once before the view is shown.
     */
    suspend fun initialize(
        configDir: String,
        cacheDir: String,
        playlistStartIndex: Int? = null,
        instanceOwnerId: Long = 0L,
    ) {
        destroyed = false
        MPVLib.create(context)

        /* set normal options (user-supplied config can override) */
        MPVLib.setOptionString("config", "yes")
        MPVLib.setOptionString("config-dir", configDir)
        for (opt in arrayOf("gpu-shader-cache-dir", "icc-cache-dir"))
            MPVLib.setOptionString(opt, cacheDir)
        initOptions()

        if (playlistStartIndex != null && playlistStartIndex >= 0) {
            MPVLib.setOptionString("playlist-start", playlistStartIndex.toString())
        }

        MPVLib.init(instanceOwnerId)

        /* 加载 SMB：优先 ManualSmbRootDao（Keystore），兼容 legacy 明文 SP */
        loadSmbConfig(context)

        /* set hardcoded options */
        postInitOptions()
        // could mess up VO init before surfaceCreated() is called
        MPVLib.setOptionString("force-window", "no")
        // need to idle at least once for playFile() logic to work
        MPVLib.setOptionString("idle", "once")

        surfaceLifecycle.initialize(currentSurfaceState(holder))
    }

    /**
     * Deinitialize libmpv.
     *
     * Call this once before the view is destroyed.
     */
    fun destroy() {
        if (destroyed) return
        destroyed = true
        surfaceLifecycle.destroy()
        // Disable surface callbacks to avoid using uninitialized mpv state
        holder.removeCallback(this)

        MPVLib.destroy()
    }

    protected abstract fun initOptions()
    protected abstract fun postInitOptions()

    protected abstract fun observeProperties()

    /**
     * Set the first file to be played once the player is ready.
     */
    fun playFile(filePath: String) {
        surfaceLifecycle.playFile(filePath)
    }

    internal fun whenSurfaceAttached(play: () -> Unit) = surfaceLifecycle.whenAttached(play)

    internal fun clearPendingPlayback() = surfaceLifecycle.clearPendingPlayback()

    /**
     * Sets the VO to use.
     * It is automatically disabled/enabled when the surface dis-/appears.
     */
    fun setVo(vo: String) {
        voInUse = vo
        MPVLib.setOptionString("vo", vo)
    }

    // Surface callbacks

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (destroyed) return
        surfaceLifecycle.onSurfaceChanged(SurfaceLifecycleState(holder.surface.isValid, width, height))
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (destroyed) return
        surfaceLifecycle.onSurfaceCreated(currentSurfaceState(holder))
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        if (destroyed) return
        surfaceLifecycle.onSurfaceDestroyed()
    }

    private fun currentSurfaceState(holder: SurfaceHolder): SurfaceLifecycleState {
        val frame = holder.surfaceFrame
        return SurfaceLifecycleState(
            valid = holder.surface.isValid,
            width = frame?.width() ?: 0,
            height = frame?.height() ?: 0,
        )
    }

    companion object {
        private const val TAG = "mpv"

        /** 从 Dao 注入多根；失败再试 legacy SP（不写日志密码） */
        private suspend fun loadSmbConfig(context: Context) {
            withContext(Dispatchers.IO) {
                SmbConfigRuntimeGate.withExclusive {
                    try {
                        val dao = `is`.xyz.mpv.data.dao.ManualSmbRootDao(context)
                        var roots = dao.getAll()
                        if (roots.isEmpty()) {
                            migrateLegacySmbIfNeeded(context, dao)
                            roots = dao.getAll()
                        }
                        if (roots.isNotEmpty()) {
                            var firstApplied = false
                            for (root in roots) {
                                val pass = try {
                                    if (root.encryptedPass.isBlank()) ""
                                    else `is`.xyz.mpv.data.KeystoreCrypto.decrypt(root.encryptedPass)
                                } catch (_: Exception) {
                                    ""
                                }
                                // Windows/部分 APK 可能缺 JNI；LinkageError 非 Exception，须单独吞掉以免启动即崩
                                try {
                                    MPVLib.smbAddRoot(
                                        root.id, root.host, root.port, root.user, pass, root.share, root.subpath
                                    )
                                    if (!firstApplied) {
                                        MPVLib.smbSetConfig(root.host, root.port, root.user, pass, root.share)
                                        firstApplied = true
                                    }
                                    Log.i(TAG, "Loaded SMB root id=${root.id} host=${root.host} share=${root.share}")
                                } catch (e: UnsatisfiedLinkError) {
                                    Log.w(TAG, "smbAddRoot JNI missing; skip native inject for id=${root.id}")
                                }
                            }
                            return@withExclusive
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "SMB Dao load failed: ${e.javaClass.simpleName}")
                    }
                    val sp = PreferenceManager.getDefaultSharedPreferences(context)
                    val host = sp.getString("smb_host", "") ?: ""
                    val port = sp.getInt("smb_port", 445)
                    val user = sp.getString("smb_user", "") ?: ""
                    val pass = sp.getString("smb_pass", "") ?: ""
                    val share = sp.getString("smb_share", "") ?: ""
                    if (host.isNotEmpty() && share.isNotEmpty()) {
                        MPVLib.smbSetConfig(host, port, user, pass, share)
                        Log.i(TAG, "Loaded legacy SMB config: host=$host port=$port share=$share")
                    }
                }
            }
        }

        /** Dao 空且 legacy SP 有 P0 凭证时加密入库并清明文键 */
        private suspend fun migrateLegacySmbIfNeeded(
            context: Context,
            dao: `is`.xyz.mpv.data.dao.ManualSmbRootDao
        ) {
            val sp = PreferenceManager.getDefaultSharedPreferences(context)
            val host = sp.getString("smb_host", null) ?: return
            val p0Map = mutableMapOf<String, Any?>(
                "smb_host" to host,
                "smb_port" to sp.getInt("smb_port", 445),
                "smb_user" to (sp.getString("smb_user", "") ?: ""),
                "smb_pass" to (sp.getString("smb_pass", "") ?: ""),
                "smb_share" to (sp.getString("smb_share", "") ?: "")
            )
            when (val result = `is`.xyz.mpv.data.CredentialMigration(p0Map, `is`.xyz.mpv.data.KeystoreCrypto).migrate()) {
                is `is`.xyz.mpv.data.CredentialMigration.Result.Migrated -> {
                    result.roots.forEach { dao.insert(it) }
                    sp.edit().apply {
                        listOf("smb_host", "smb_port", "smb_user", "smb_pass", "smb_share")
                            .forEach { remove(it) }
                        apply()
                    }
                    Log.i(TAG, "Migrated legacy SMB credentials to encrypted store")
                }
                else -> { /* SessionOnly / NoP0：保留 legacy 回退路径 */ }
            }
        }
    }
}
