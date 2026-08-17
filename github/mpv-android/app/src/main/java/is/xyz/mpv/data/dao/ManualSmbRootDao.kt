package `is`.xyz.mpv.data.dao

import android.content.Context
import android.content.SharedPreferences
import `is`.xyz.mpv.data.entity.SmbRootEntity
import org.json.JSONArray
import org.json.JSONObject

// 手动实现的 SmbRootDao：用 SharedPreferences + JSON 持久化
// 用于 Room compiler 不可用时的降级（AGP 9.x 内置 Kotlin 工具链兼容性问题）
// Room compiler 恢复后可无缝切换回 Room 生成的实现
class ManualSmbRootDao(context: Context) : SmbRootDao {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    override suspend fun insert(root: SmbRootEntity): Long = synchronized(lock) {
        val list = readAll()
        val newId = if (root.id != 0L) root.id else (list.maxOfOrNull { it.id } ?: 0) + 1
        val withId = root.copy(id = newId)
        writeAll(list + withId)
        newId
    }

    override suspend fun update(root: SmbRootEntity) = synchronized(lock) {
        val list = readAll().map { if (it.id == root.id) root else it }
        writeAll(list)
        Unit
    }

    override suspend fun delete(root: SmbRootEntity) = synchronized(lock) {
        val list = readAll().filter { it.id != root.id }
        writeAll(list)
        Unit
    }

    override suspend fun getById(id: Long): SmbRootEntity? = synchronized(lock) {
        readAll().find { it.id == id }
    }

    override suspend fun getAll(): List<SmbRootEntity> = synchronized(lock) {
        readAll().sortedBy { it.sortOrder }
    }

    private fun readAll(): List<SmbRootEntity> {
        val json = prefs.getString(KEY_ROOTS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SmbRootEntity(
                    id = o.getLong("id"),
                    displayName = o.getString("displayName"),
                    host = o.getString("host"),
                    port = o.optInt("port", 445),
                    user = o.optString("user", ""),
                    encryptedPass = o.optString("encryptedPass", ""),
                    share = o.getString("share"),
                    subpath = o.optString("subpath", ""),
                    trashRelativePath = o.optString("trashRelativePath", "").ifEmpty { null },
                    trashVerified = o.optBoolean("trashVerified", false),
                    sortOrder = o.optInt("sortOrder", 0)
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun writeAll(list: List<SmbRootEntity>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("displayName", r.displayName)
                put("host", r.host)
                put("port", r.port)
                put("user", r.user)
                put("encryptedPass", r.encryptedPass)
                put("share", r.share)
                put("subpath", r.subpath)
                put("trashRelativePath", r.trashRelativePath ?: "")
                put("trashVerified", r.trashVerified)
                put("sortOrder", r.sortOrder)
            })
        }
        check(prefs.edit().putString(KEY_ROOTS, arr.toString()).commit()) {
            "SMB root persistence commit failed"
        }
    }

    companion object {
        private const val PREFS_NAME = "smb_roots_manual"
        private const val KEY_ROOTS = "roots_json"
    }
}
