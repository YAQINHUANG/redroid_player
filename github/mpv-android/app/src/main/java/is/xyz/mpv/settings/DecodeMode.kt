package `is`.xyz.mpv.settings

import android.content.Context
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
    SOFTWARE("no", "no", R.string.decode_mode_software);

    fun displayLabel(context: Context): String = context.getString(labelRes)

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
