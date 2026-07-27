package `is`.xyz.mpv.player

import android.content.SharedPreferences
import org.json.JSONObject
import java.security.MessageDigest

/**
 * 字幕/音轨偏好三级持久化：影片 > 目录 > 全局。
 *
 * 存储：SharedPreferences + JSON value。键设计：
 *   track_pref_global
 *   track_pref_dir:<sha256(uri).take(16)>
 *   track_pref_file:<sha256(uri).take(16)>
 *
 * granularity：file（默认）/ dir / global。写入和读取都严格服从当前粒度。
 * 所有 save* 方法均采用字段级合并（新字段覆盖旧字段，未指定字段保留），
 * 确保 recordSubPreference/recordAudioPreference 单字段保存不会丢失其他字段。
 *
 * 影片粒度允许保存当前文件内的临时 ID；目录/全局粒度由调用方仅写入可复用的语言身份。
 */
class TrackPreferenceStore(
    private val prefs: SharedPreferences,
    private val granularity: String = "file"
) {
    fun get(uri: String): TrackPreference {
        val layers = when (granularity) {
            "global" -> arrayOf(stableLayer(read("track_pref_global")))
            "dir" -> arrayOf(
                stableLayer(read("track_pref_dir:" + hash(dirOf(uri)))),
                stableLayer(read("track_pref_global"))
            )
            else -> arrayOf(
                read("track_pref_file:" + hash(uri)),
                stableLayer(read("track_pref_dir:" + hash(dirOf(uri)))),
                stableLayer(read("track_pref_global"))
            )
        }
        return merge(*layers)
    }

    fun saveForFile(uri: String, pref: TrackPreference) {
        when (granularity) {
            "dir" -> saveForDir(dirOf(uri), stableLayer(pref)!!)
            "global" -> saveForGlobal(stableLayer(pref)!!)
            else -> mergeWrite("track_pref_file:" + hash(uri), pref)
        }
    }

    fun saveForDir(dirUri: String, pref: TrackPreference) {
        when (granularity) {
            "global" -> saveForGlobal(stableLayer(pref)!!)
            else -> mergeWrite("track_pref_dir:" + hash(dirUri), stableLayer(pref)!!)
        }
    }

    fun saveForGlobal(pref: TrackPreference) {
        mergeWrite("track_pref_global", stableLayer(pref)!!)
    }

    /** 替换字幕身份，同时保留同一层已有的音轨身份。 */
    fun saveSubtitleForFile(uri: String, pref: TrackPreference) {
        val safePref = if (granularity == "file") pref else stableLayer(pref)!!
        mergeWrite(targetKey(uri), safePref, replaceSubtitle = true)
    }

    /** 替换音轨身份，同时保留同一层已有的字幕身份。 */
    fun saveAudioForFile(uri: String, pref: TrackPreference) {
        val safePref = if (granularity == "file") pref else stableLayer(pref)!!
        mergeWrite(targetKey(uri), safePref, replaceAudio = true)
    }

    /** 暴露当前粒度，供 MPVActivity.onResume 判断是否需重建 store。 */
    fun granularityExposed(): String = granularity

    private fun dirOf(uri: String): String = uri.substringBeforeLast('/').ifEmpty { uri }

    private fun merge(vararg layers: TrackPreference?): TrackPreference {
        // 字段级优先合并：取首个非 null 字段
        var sid: Int? = null
        var aid: Int? = null
        var subLang: String? = null
        var audioLang: String? = null
        var subExternalFilename: String? = null
        var audioExternalFilename: String? = null
        for (p in layers) {
            if (p == null) continue
            if (sid == null) sid = p.sid
            if (aid == null) aid = p.aid
            if (subLang == null) subLang = p.subLang
            if (audioLang == null) audioLang = p.audioLang
            if (subExternalFilename == null) subExternalFilename = p.subExternalFilename
            if (audioExternalFilename == null) audioExternalFilename = p.audioExternalFilename
        }
        return TrackPreference(
            sid = sid,
            aid = aid,
            subLang = subLang,
            audioLang = audioLang,
            subExternalFilename = subExternalFilename,
            audioExternalFilename = audioExternalFilename
        )
    }

    /**
     * 字段级合并写入：先读 key 已有偏好，新字段覆盖旧字段，未指定字段保留。
     * 确保 recordSubPreference(sid) 不丢失已存的 aid，反之亦然。
     */
    private fun mergeWrite(
        key: String,
        pref: TrackPreference,
        replaceSubtitle: Boolean = false,
        replaceAudio: Boolean = false
    ) {
        val existing = read(key) ?: TrackPreference()
        val merged = TrackPreference(
            sid = if (replaceSubtitle) pref.sid else pref.sid ?: existing.sid,
            aid = if (replaceAudio) pref.aid else pref.aid ?: existing.aid,
            subLang = if (replaceSubtitle) pref.subLang else pref.subLang ?: existing.subLang,
            audioLang = if (replaceAudio) pref.audioLang else pref.audioLang ?: existing.audioLang,
            subExternalFilename = if (replaceSubtitle) {
                pref.subExternalFilename
            } else {
                pref.subExternalFilename ?: existing.subExternalFilename
            },
            audioExternalFilename = if (replaceAudio) {
                pref.audioExternalFilename
            } else {
                pref.audioExternalFilename ?: existing.audioExternalFilename
            },
            updatedAt = System.currentTimeMillis()
        )
        write(key, merged)
    }

    private fun targetKey(uri: String): String = when (granularity) {
        "global" -> "track_pref_global"
        "dir" -> "track_pref_dir:" + hash(dirOf(uri))
        else -> "track_pref_file:" + hash(uri)
    }

    /** 清理旧版本曾写入目录/全局层的临时正数 ID 和文件专属 URI。 */
    private fun stableLayer(pref: TrackPreference?): TrackPreference? = pref?.copy(
        sid = pref.sid?.takeIf { it == -1 },
        aid = pref.aid?.takeIf { it == -1 },
        subExternalFilename = null,
        audioExternalFilename = null
    )

    private fun read(key: String): TrackPreference? {
        val json = prefs.getString(key, null) ?: return null
        return try {
            parseJson(json)
        } catch (_: Exception) {
            // 解析失败 → 删除 key 防止反复失败
            prefs.edit().remove(key).apply()
            null
        }
    }

    private fun write(key: String, pref: TrackPreference) {
        prefs.edit().putString(key, toJson(pref)).apply()
    }

    companion object {
        fun hash(uri: String): String {
            val md = MessageDigest.getInstance("SHA-256")
            val bytes = md.digest(uri.toByteArray(Charsets.UTF_8))
            return bytes.take(16).joinToString("") { "%02x".format(it) }
        }

        fun parseJson(json: String): TrackPreference {
            val o = JSONObject(json)
            return TrackPreference(
                sid = if (o.has("sid") && !o.isNull("sid")) o.getInt("sid") else null,
                aid = if (o.has("aid") && !o.isNull("aid")) o.getInt("aid") else null,
                subLang = if (o.has("subLang") && !o.isNull("subLang")) o.getString("subLang") else null,
                audioLang = if (o.has("audioLang") && !o.isNull("audioLang")) o.getString("audioLang") else null,
                subExternalFilename = if (o.has("subExternalFilename") && !o.isNull("subExternalFilename")) {
                    o.getString("subExternalFilename")
                } else null,
                audioExternalFilename = if (o.has("audioExternalFilename") && !o.isNull("audioExternalFilename")) {
                    o.getString("audioExternalFilename")
                } else null,
                updatedAt = if (o.has("updatedAt")) o.getLong("updatedAt") else 0
            )
        }

        fun toJson(pref: TrackPreference): String {
            val o = JSONObject()
            o.put("sid", pref.sid)
            o.put("aid", pref.aid)
            o.put("subLang", pref.subLang)
            o.put("audioLang", pref.audioLang)
            o.put("subExternalFilename", pref.subExternalFilename)
            o.put("audioExternalFilename", pref.audioExternalFilename)
            o.put("updatedAt", pref.updatedAt)
            return o.toString()
        }
    }
}
