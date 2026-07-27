package `is`.xyz.mpv.player

/**
 * 字幕/音轨偏好应用状态机。
 *
 * START_FILE 后分别等待字幕和音轨目标出现在 track-list，成功应用后各自锁定。
 * 异步 sub-add 可触发后续 track-list；用户手动选择会提前锁定，避免被异步结果覆盖。
 *
 * 通过 MpvController 接口与 mpv 交互，便于测试。
 *
 * 轨道 ID 仅在当前文件有效，因此应用前必须确认 ID 或稳定身份确实存在。
 */
class TrackPreferenceApplier(
    private val store: TrackPreferenceStore,
    private val mpv: MpvController
) {
    interface MpvController {
        fun setSid(sid: Int)
        fun setAid(aid: Int)
    }

    private var currentUri: String? = null
    private var subtitleApplied = false
    private var audioApplied = false
    private var defaultSubLang: String? = null
    private var defaultAudioLang: String? = null
    private var externalSubtitleLookupFinished = false

    /** 上次 onTrackListReady 应用的 sid 偏好；null 表示未应用 sid（用户无偏好）。 */
    var lastAppliedSid: Int? = null
        private set

    /** 上次 onTrackListReady 应用的 aid 偏好；null 表示未应用 aid（用户无偏好）。 */
    var lastAppliedAid: Int? = null
        private set

    fun onStartFile(
        uri: String,
        defaultSubLang: String? = null,
        defaultAudioLang: String? = null
    ) {
        currentUri = uri
        subtitleApplied = false
        audioApplied = false
        this.defaultSubLang = defaultSubLang
        this.defaultAudioLang = defaultAudioLang
        externalSubtitleLookupFinished = false
        lastAppliedSid = null
        lastAppliedAid = null
    }

    fun onTrackListReady(
        subtitleTracks: List<TrackIdentity>,
        audioTracks: List<TrackIdentity>
    ) {
        val uri = currentUri ?: return
        val pref = store.get(uri)

        if (!subtitleApplied) {
            val target = resolveTrack(
                tracks = subtitleTracks,
                id = pref.sid,
                languages = pref.subLang ?: defaultSubLang,
                externalFilename = pref.subExternalFilename,
                allowExternalFallback = externalSubtitleLookupFinished
            )
            if (target != null) {
                mpv.setSid(target)
                lastAppliedSid = target
                subtitleApplied = true
            } else if (!hasSelection(
                    id = pref.sid,
                    languages = pref.subLang ?: defaultSubLang,
                    externalFilename = pref.subExternalFilename
                )
            ) {
                subtitleApplied = true
            }
        }

        if (!audioApplied) {
            val target = resolveTrack(
                tracks = audioTracks,
                id = pref.aid,
                languages = pref.audioLang ?: defaultAudioLang,
                externalFilename = pref.audioExternalFilename,
                allowExternalFallback = true
            )
            if (target != null) {
                mpv.setAid(target)
                lastAppliedAid = target
                audioApplied = true
            } else if (!hasSelection(
                    id = pref.aid,
                    languages = pref.audioLang ?: defaultAudioLang,
                    externalFilename = pref.audioExternalFilename
                )
            ) {
                audioApplied = true
            }
        }
    }

    fun onUserSubtitleSelected() {
        subtitleApplied = true
    }

    fun onUserAudioSelected() {
        audioApplied = true
    }

    fun onExternalSubtitleLookupFinished() {
        externalSubtitleLookupFinished = true
    }

    fun onPlaybackRestart() {
        // 不重置应用状态，避免覆盖用户中途切换
    }

    private fun resolveTrack(
        tracks: List<TrackIdentity>,
        id: Int?,
        languages: String?,
        externalFilename: String?,
        allowExternalFallback: Boolean
    ): Int? {
        if (id == -1 || languages.equals("off", ignoreCase = true)) return -1
        val preferredLanguages = languages?.takeUnless {
            it.isBlank() || it.equals("original", ignoreCase = true)
        }

        if (externalFilename != null) {
            val externalTrack = tracks.firstOrNull {
                normalizeFilename(it.externalFilename) == normalizeFilename(externalFilename)
            }
            if (externalTrack != null) return externalTrack.id
            if (!allowExternalFallback) return null
        }

        // 保存了外挂稳定身份时，旧 ID 只属于原文件轨道表，缺失后不得复用。
        if (id != null && externalFilename == null) {
            val byId = tracks.firstOrNull { it.id == id }
            if (byId != null && (
                    preferredLanguages == null ||
                        languageRank(byId.lang, preferredLanguages) != null
                    )
            ) {
                return byId.id
            }
        }

        if (preferredLanguages != null) {
            return tracks.mapNotNull { track ->
                languageRank(track.lang, preferredLanguages)?.let { rank -> rank to track.id }
            }.minByOrNull { it.first }?.second
        }
        return null
    }

    private fun hasSelection(id: Int?, languages: String?, externalFilename: String?): Boolean =
        id != null || externalFilename != null || !languages.isNullOrOriginal()

    private fun languageRank(lang: String?, preferred: String): Int? {
        val actual = normalizeLanguage(lang) ?: return null
        return preferred.split(',')
            .mapNotNull(::normalizeLanguage)
            .indexOfFirst { wanted ->
                actual == wanted || actual.startsWith("$wanted-")
            }
            .takeIf { it >= 0 }
    }

    private fun normalizeLanguage(value: String?): String? =
        value?.trim()?.lowercase()?.replace('_', '-')?.takeIf { it.isNotEmpty() }

    private fun String?.isNullOrOriginal(): Boolean =
        this.isNullOrBlank() || this.equals("original", ignoreCase = true)

    private fun normalizeFilename(value: String?): String? =
        value?.removePrefix("file://")?.replace('\\', '/')
}
