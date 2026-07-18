package `is`.xyz.mpv

import android.app.Application
import android.content.Context
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/** 强制应用界面语言为简体中文（Redroid 默认 en-US；不跟随系统其它 locale）。 */
class MpvApp : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(wrapZhCn(base))
    }

    override fun onCreate() {
        super.onCreate()
        // AppCompat 路径：锁定应用级 locale，避免 Activity 资源回落到 values-ja 等
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("zh-CN"))
    }

    companion object {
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
