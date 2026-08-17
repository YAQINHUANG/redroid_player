package `is`.xyz.mpv.data.dao

import android.content.Context
import android.content.SharedPreferences
import `is`.xyz.mpv.data.entity.RecycleBinEntity
import org.json.JSONArray
import org.json.JSONObject

// 手动实现的 RecycleBinDao：用 SharedPreferences + JSON 持久化
// 用于 Room compiler 不可用时的降级（AGP 9.x 内置 Kotlin 工具链兼容性问题）
class ManualRecycleBinDao(context: Context) : RecycleBinDao {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    override suspend fun insert(item: RecycleBinEntity): Long = synchronized(lock) {
        val list = readAll()
        val newId = if (item.id != 0L) item.id else (list.maxOfOrNull { it.id } ?: 0) + 1
        val withId = item.copy(id = newId)
        writeAll(list + withId)
        newId
    }

    override suspend fun delete(item: RecycleBinEntity) = synchronized(lock) {
        val list = readAll().filter { it.id != item.id }
        writeAll(list)
        Unit
    }

    override suspend fun getByRoot(rootId: Long): List<RecycleBinEntity> = synchronized(lock) {
        readAll().filter { it.rootId == rootId }.sortedByDescending { it.deletedAt }
    }

    override suspend fun getAll(): List<RecycleBinEntity> = synchronized(lock) {
        readAll().sortedByDescending { it.deletedAt }
    }

    override suspend fun deleteOlderThan(before: Long): Int = synchronized(lock) {
        val list = readAll()
        val toDelete = list.filter { it.deletedAt < before }
        writeAll(list.filter { it.deletedAt >= before })
        toDelete.size
    }

    private fun readAll(): List<RecycleBinEntity> {
        val json = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                RecycleBinEntity(
                    id = o.getLong("id"),
                    rootId = o.getLong("rootId"),
                    origPath = o.getString("origPath"),
                    trashPath = o.getString("trashPath"),
                    deletedAt = o.getLong("deletedAt"),
                    isDirectory = o.getBoolean("isDirectory"),
                    operationId = o.optString("operationId", "")
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun writeAll(list: List<RecycleBinEntity>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("rootId", r.rootId)
                put("origPath", r.origPath)
                put("trashPath", r.trashPath)
                put("deletedAt", r.deletedAt)
                put("isDirectory", r.isDirectory)
                put("operationId", r.operationId)
            })
        }
        check(prefs.edit().putString(KEY_ITEMS, arr.toString()).commit()) {
            "recycle bin registry commit failed"
        }
    }

    companion object {
        private const val PREFS_NAME = "recycle_bin_manual"
        private const val KEY_ITEMS = "items_json"
    }
}
