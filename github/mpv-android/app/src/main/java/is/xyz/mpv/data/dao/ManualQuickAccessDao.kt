package `is`.xyz.mpv.data.dao

import android.content.Context
import android.content.SharedPreferences
import `is`.xyz.mpv.data.entity.QuickAccessEntity
import org.json.JSONArray
import org.json.JSONObject

// 手动实现的 QuickAccessDao：用 SharedPreferences + JSON 持久化
// 用于 Room compiler 不可用时的降级（AGP 9.x 内置 Kotlin 工具链兼容性问题）
// Room compiler 恢复后可无缝切换回 Room 生成的实现
class ManualQuickAccessDao(context: Context) : QuickAccessDao {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override suspend fun insert(item: QuickAccessEntity): Long = synchronized(storageLock) {
        val list = readAll()
        val newId = if (item.id != 0L) item.id else (list.maxOfOrNull { it.id } ?: 0) + 1
        val withId = item.copy(id = newId)
        writeAll(list + withId)
        newId
    }

    override suspend fun update(item: QuickAccessEntity) = synchronized(storageLock) {
        val list = readAll().map { if (it.id == item.id) item else it }
        writeAll(list)
        Unit
    }

    override suspend fun delete(item: QuickAccessEntity) = synchronized(storageLock) {
        val list = readAll().filter { it.id != item.id }
        writeAll(list)
        Unit
    }

    override suspend fun getAll(): List<QuickAccessEntity> = synchronized(storageLock) {
        readAll().sortedBy { it.sortOrder }
    }

    private fun readAll(): List<QuickAccessEntity> {
        val json = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                QuickAccessEntity(
                    id = o.getLong("id"),
                    rootId = if (o.has("rootId") && !o.isNull("rootId")) o.getLong("rootId") else null,
                    path = o.getString("path"),
                    displayName = o.getString("displayName"),
                    type = o.getString("type"),
                    sortOrder = o.optInt("sortOrder", 0)
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun writeAll(list: List<QuickAccessEntity>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("rootId", r.rootId)
                put("path", r.path)
                put("displayName", r.displayName)
                put("type", r.type)
                put("sortOrder", r.sortOrder)
            })
        }
        prefs.edit().putString(KEY_ITEMS, arr.toString()).apply()
    }

    private companion object {
        // SharedPreferences 的读改写必须跨 DAO 实例串行化。
        val storageLock = Any()
        private const val PREFS_NAME = "quick_access_manual"
        private const val KEY_ITEMS = "items_json"
    }
}
