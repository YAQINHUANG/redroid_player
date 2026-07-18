package `is`.xyz.mpv.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import `is`.xyz.mpv.data.entity.QuickAccessEntity

@Dao
interface QuickAccessDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: QuickAccessEntity): Long

    @Update
    suspend fun update(item: QuickAccessEntity)

    @Delete
    suspend fun delete(item: QuickAccessEntity)

    @Query("SELECT * FROM quick_access ORDER BY sortOrder ASC")
    suspend fun getAll(): List<QuickAccessEntity>
}
