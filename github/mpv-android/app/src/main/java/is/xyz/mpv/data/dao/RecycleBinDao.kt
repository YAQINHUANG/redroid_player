package `is`.xyz.mpv.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import `is`.xyz.mpv.data.entity.RecycleBinEntity

@Dao
interface RecycleBinDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: RecycleBinEntity): Long

    @Delete
    suspend fun delete(item: RecycleBinEntity)

    @Query("SELECT * FROM recycle_bin WHERE rootId = :rootId ORDER BY deletedAt DESC")
    suspend fun getByRoot(rootId: Long): List<RecycleBinEntity>

    @Query("SELECT * FROM recycle_bin ORDER BY deletedAt DESC")
    suspend fun getAll(): List<RecycleBinEntity>

    @Query("DELETE FROM recycle_bin WHERE deletedAt < :before")
    suspend fun deleteOlderThan(before: Long): Int
}
