package `is`.xyz.mpv.data

import androidx.room.Database
import androidx.room.RoomDatabase
import `is`.xyz.mpv.data.dao.QuickAccessDao
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.dao.RecycleBinDao
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.QuickAccessEntity
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.data.entity.RecycleBinEntity
import `is`.xyz.mpv.data.entity.SmbRootEntity

@Database(
    entities = [
        SmbRootEntity::class,
        QuickAccessEntity::class,
        RecycleBinEntity::class,
        RecentEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun smbRootDao(): SmbRootDao
    abstract fun quickAccessDao(): QuickAccessDao
    abstract fun recycleBinDao(): RecycleBinDao
    abstract fun recentDao(): RecentDao
}
