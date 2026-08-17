package `is`.xyz.mpv.data.dao

import android.content.Context
import android.content.SharedPreferences
import `is`.xyz.mpv.data.entity.PendingRecycleBinEntity
import org.json.JSONArray
import org.json.JSONObject

/** SharedPreferences pending 日志；commit 保证进程崩溃前不会只停留在内存。 */
class ManualRecycleBinTransactionStore(context: Context) : RecycleBinTransactionStore {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    override suspend fun put(item: PendingRecycleBinEntity) = synchronized(lock) {
        val list = readAll().filter { it.operationId != item.operationId } + item
        writeAll(list)
    }

    override suspend fun getAll(): List<PendingRecycleBinEntity> = synchronized(lock) {
        readAll()
    }

    override suspend fun remove(operationId: String) = synchronized(lock) {
        writeAll(readAll().filter { it.operationId != operationId })
    }

    private fun readAll(): List<PendingRecycleBinEntity> {
        val json = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { index ->
                val item = arr.getJSONObject(index)
                PendingRecycleBinEntity(
                    operationId = item.getString("operationId"),
                    rootId = item.getLong("rootId"),
                    origPath = item.getString("origPath"),
                    trashPath = item.getString("trashPath"),
                    deletedAt = item.getLong("deletedAt"),
                    isDirectory = item.getBoolean("isDirectory"),
                    operation = item.optString("operation", "MOVE"),
                    registryId = item.optLong("registryId", 0L)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeAll(list: List<PendingRecycleBinEntity>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(JSONObject().apply {
                put("operationId", item.operationId)
                put("rootId", item.rootId)
                put("origPath", item.origPath)
                put("trashPath", item.trashPath)
                put("deletedAt", item.deletedAt)
                put("isDirectory", item.isDirectory)
                put("operation", item.operation)
                put("registryId", item.registryId)
            })
        }
        check(prefs.edit().putString(KEY_ITEMS, arr.toString()).commit()) {
            "recycle bin pending journal commit failed"
        }
    }

    companion object {
        private const val PREFS_NAME = "recycle_bin_transactions"
        private const val KEY_ITEMS = "pending_json"
    }
}
