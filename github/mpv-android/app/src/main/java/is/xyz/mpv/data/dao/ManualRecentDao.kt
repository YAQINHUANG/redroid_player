package `is`.xyz.mpv.data.dao

import android.content.Context
import android.content.SharedPreferences
import `is`.xyz.mpv.data.entity.RecentEntity
import org.json.JSONArray
import org.json.JSONObject

// 手动实现的 RecentDao：用 SharedPreferences + JSON 持久化
// 用于 Room compiler 不可用时的降级（AGP 9.x 内置 Kotlin 工具链兼容性问题）
// Room compiler 恢复后可无缝切换回 Room 生成的实现
class ManualRecentDao(context: Context) : RecentDao {
    companion object {
        const val MAX_ITEMS = 100
        private const val PREFS_NAME = "recent_manual"
        private const val KEY_ITEMS = "items_json"
        private val storageLock = Any()
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    override suspend fun insert(item: RecentEntity): Long = synchronized(storageLock) {
        val list = readAll().toMutableList()
        // 同 URI 替换（模拟 OnConflictStrategy.REPLACE）
        val existingIdx = list.indexOfFirst { it.uri == item.uri }
        val newId = if (existingIdx >= 0) {
            list[existingIdx] = item.copy(id = list[existingIdx].id)
            list[existingIdx].id
        } else {
            val id = if (item.id != 0L) item.id else (list.maxOfOrNull { it.id } ?: 0) + 1
            list.add(item.copy(id = id))
            id
        }
        val trimmed = list.sortedByDescending { it.lastPlayed }.take(MAX_ITEMS)
        if (writeAll(trimmed)) newId else -1L
    }

    override suspend fun getRecent(limit: Int): List<RecentEntity> = synchronized(storageLock) {
        readAll().sortedByDescending { it.lastPlayed }.take(limit.coerceAtLeast(0))
    }

    override suspend fun getByUri(uri: String): RecentEntity? = synchronized(storageLock) {
        readAll().find { it.uri == uri }
    }

    override suspend fun deleteByUri(uri: String): Int = synchronized(storageLock) {
        val list = readAll()
        if (list.none { it.uri == uri }) return@synchronized 0
        if (writeAll(list.filter { it.uri != uri })) 1 else -1
    }

    private fun readAll(): List<RecentEntity> {
        val json = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                RecentEntity(
                    id = o.getLong("id"),
                    uri = o.getString("uri"),
                    title = o.getString("title"),
                    position = o.optLong("position", 0),
                    duration = o.optLong("duration", 0),
                    lastPlayed = o.getLong("lastPlayed")
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun writeAll(list: List<RecentEntity>): Boolean {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("uri", r.uri)
                put("title", r.title)
                put("position", r.position)
                put("duration", r.duration)
                put("lastPlayed", r.lastPlayed)
            })
        }
        return prefs.edit().putString(KEY_ITEMS, arr.toString()).commit()
    }
}
