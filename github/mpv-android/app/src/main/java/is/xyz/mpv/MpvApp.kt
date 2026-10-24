package `is`.xyz.mpv

import android.app.Application
import android.content.Context
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import `is`.xyz.mpv.smb.SmbRecoveryRegistry
import `is`.xyz.mpv.smb.SmbRecoveryPhase
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbRecoveryService
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.smb.SmbNative
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.data.KeystoreCrypto
import java.util.Locale

/** 强制应用界面语言为简体中文（Redroid 默认 en-US；不跟随系统其它 locale）。 */
class MpvApp : Application() {
    lateinit var recoveryRegistry: SmbRecoveryRegistry
        private set
    private lateinit var recoveryService: SmbRecoveryService

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(wrapZhCn(base))
    }

    override fun onCreate() {
        super.onCreate()
        recoveryRegistry = SmbRecoveryRegistry(noBackupFilesDir)
        recoveryRegistryInstance = recoveryRegistry
        applicationContextInstance = applicationContext
        val recoveryRepository = SmbRepository(
            ManualSmbRootDao(applicationContext), KeystoreCrypto, SmbNative.Default, recoveryRegistry
        )
        recoveryService = SmbRecoveryService(recoveryRegistry, recoveryRepository)
        recoveryService.start()
        // AppCompat 路径：锁定应用级 locale，避免 Activity 资源回落到 values-ja 等
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("zh-CN"))
    }

    companion object {
        @Volatile
        private var recoveryRegistryInstance: SmbRecoveryRegistry? = null
        @Volatile
        private var applicationContextInstance: Context? = null

        fun recoveryRegistryOrNull(): SmbRecoveryRegistry? = recoveryRegistryInstance

        fun recoveryContextOrNull(): Context? = applicationContextInstance

        /** Native 在真实提交点回写实际 temp/final/backup marker 后授权本地摘要。 */
        @JvmStatic
        fun authorizeRecoveryMarker(
            token: String,
            markerSha256: String,
            phaseWireValue: Int,
            generation: Long
        ): Int {
            val phase = SmbRecoveryPhase.fromWire(phaseWireValue)
                ?: return SmbErrorCode.RECOVERY_UNTRUSTED
            return recoveryRegistryInstance?.authorize(
                token, markerSha256, phase, generation
            ) ?: SmbErrorCode.RECOVERY_UNTRUSTED
        }

        private val ZH_CN = Locale("zh", "CN")

        fun wrapZhCn(context: Context): Context {
            Locale.setDefault(ZH_CN)
            val config = context.resources.configuration
            config.setLocale(ZH_CN)
            config.setLocales(LocaleList(ZH_CN))
            return context.createConfigurationContext(config)
        }
    }
}
