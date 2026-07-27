package `is`.xyz.mpv.player

/** 等待人工添加的外挂轨道出现在 track-list，再保存其稳定身份。 */
class PendingTrackPreferenceAdd {
    private var generation: Long? = null
    private var filename: String? = null

    @Synchronized
    fun begin(generation: Long, filename: String) {
        this.generation = generation
        this.filename = normalize(filename)
    }

    @Synchronized
    fun consume(
        generation: Long,
        tracks: List<TrackIdentity>
    ): TrackIdentity? {
        if (this.generation != generation) return null
        val expected = filename ?: return null
        val track = tracks.firstOrNull {
            normalize(it.externalFilename) == expected
        } ?: return null
        clear()
        return track
    }

    /** 命令无返回码时由超时兜底；只清理仍指向同一请求的 pending。 */
    @Synchronized
    fun expire(generation: Long, filename: String): Boolean {
        if (this.generation != generation || this.filename != normalize(filename)) {
            return false
        }
        clear()
        return true
    }

    @Synchronized
    fun clear() {
        generation = null
        filename = null
    }

    private fun normalize(value: String?): String? =
        value?.removePrefix("file://")?.replace('\\', '/')
}
