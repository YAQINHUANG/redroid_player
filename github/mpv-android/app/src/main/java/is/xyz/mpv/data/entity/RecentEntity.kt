package `is`.xyz.mpv.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "recent")
data class RecentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,                  // nassmb:// 或 file:// 或 content://
    val title: String,
    val position: Long = 0,           // 续播位置 ms
    val duration: Long = 0,
    val lastPlayed: Long
)
