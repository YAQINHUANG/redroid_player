package `is`.xyz.mpv.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "quick_access")
data class QuickAccessEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rootId: Long?,                // null = 本地
    val path: String,                 // 完整路径或 URI
    val displayName: String,
    val type: String,                 // "smb_dir" | "local_dir" | "smb_video" | "local_video"
    val sortOrder: Int = 0
)
