package `is`.xyz.mpv.player

/** 当前轨道的可持久化身份。 */
data class TrackIdentity(
    val id: Int,
    val lang: String? = null,
    val externalFilename: String? = null
)

/** 字幕/音轨偏好。null 字段表示"未指定"，让 mpv 或下一级偏好决定。 */
data class TrackPreference(
    val sid: Int? = null,          // mpv track id；-1=关闭；null=未指定
    val aid: Int? = null,          // 同上
    val subLang: String? = null,
    val audioLang: String? = null,
    val subExternalFilename: String? = null,
    val audioExternalFilename: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * 把当前选择转换为适合目标粒度的身份。
 *
 * mpv 轨道 ID 只在当前文件内稳定，目录/全局偏好不得保存普通正数 ID。
 */
object TrackPreferenceSelection {
    fun forSubtitle(granularity: String, track: TrackIdentity): TrackPreference {
        if (track.id == -1) return TrackPreference(sid = -1)
        return if (granularity == "file") {
            TrackPreference(
                sid = track.id,
                subLang = track.lang,
                subExternalFilename = track.externalFilename
            )
        } else {
            TrackPreference(subLang = track.lang)
        }
    }

    fun forAudio(granularity: String, track: TrackIdentity): TrackPreference {
        if (track.id == -1) return TrackPreference(aid = -1)
        return if (granularity == "file") {
            TrackPreference(
                aid = track.id,
                audioLang = track.lang,
                audioExternalFilename = track.externalFilename
            )
        } else {
            TrackPreference(audioLang = track.lang)
        }
    }
}
