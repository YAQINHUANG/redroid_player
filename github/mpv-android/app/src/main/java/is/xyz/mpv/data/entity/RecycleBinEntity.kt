package `is`.xyz.mpv.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "recycle_bin")
data class RecycleBinEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rootId: Long,
    val origPath: String,             // 原路径
    val trashPath: String,            // 回收站内路径
    val deletedAt: Long,              // 删除时间戳
    val isDirectory: Boolean
)
