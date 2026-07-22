package `is`.xyz.mpv.settings

import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import `is`.xyz.mpv.R

/** V3.5 屏⑰ 解码模式：prefs ↔ mpv hwdec */
enum class DecodeMode(
    val prefValue: String,
    val hwdec: String,
    @StringRes val labelRes: Int
) {
    AUTO("auto", "mediacodec,mediacodec-copy", R.string.decode_mode_auto),
    MEDIACODEC("mediacodec", "mediacodec", R.string.decode_mode_mediacodec),
    MEDIACODEC_COPY("mediacodec-copy", "mediacodec-copy", R.string.decode_mode_mediacodec_copy),
    // R0-8: VAAPI 硬解（仅 x86_64 Redroid + Intel GPU）；AUTO 的 VAAPI 优先由 effectiveHwdec() 运行期 ABI 检测注入
    VAAPI("vaapi", "vaapi", R.string.decode_mode_vaapi),
    VAAPI_COPY("vaapi-copy", "vaapi-copy", R.string.decode_mode_vaapi_copy),
    SOFTWARE("no", "no", R.string.decode_mode_software);

    fun displayLabel(context: Context): String = context.getString(labelRes)

    /**
     * R0-8: 返回考虑当前 ABI 后实际应设置的 hwdec 值。
     * x86_64 设备上 AUTO 模式注入 VAAPI 优先回退链；其他 ABI 保持原值避免启动延迟。
     * 供 MPVView 初始化和 DecodeModePanel 运行期切换共用，保证一致。
     */
    fun effectiveHwdec(): String =
        if (this == AUTO && Build.SUPPORTED_ABIS.any { it == "x86_64" }) {
            "vaapi-copy,vaapi,mediacodec,mediacodec-copy"
        } else {
            hwdec
        }

    companion object {
        const val PREF_KEY = "decode_mode"

        fun fromPref(value: String?): DecodeMode =
            entries.find { it.prefValue == value } ?: AUTO

        fun fromLegacyHardwareDecoding(enabled: Boolean): DecodeMode =
            if (enabled) AUTO else SOFTWARE

        /** 读 prefs：优先 decode_mode，否则回退 hardware_decoding */
        fun resolve(prefs: android.content.SharedPreferences): DecodeMode {
            val raw = prefs.getString(PREF_KEY, null)
            if (raw != null) return fromPref(raw)
            return fromLegacyHardwareDecoding(prefs.getBoolean("hardware_decoding", true))
        }
    }
}
