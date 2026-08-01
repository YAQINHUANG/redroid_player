package `is`.xyz.mpv.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import `is`.xyz.mpv.data.entity.RecentEntity

@Dao
interface RecentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: RecentEntity): Long

    @Query("SELECT * FROM recent ORDER BY lastPlayed DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 20): List<RecentEntity>

    @Query("SELECT * FROM recent WHERE uri = :uri")
    suspend fun getByUri(uri: String): RecentEntity?

    @Query("DELETE FROM recent WHERE uri = :uri")
    suspend fun deleteByUri(uri: String): Int
}
