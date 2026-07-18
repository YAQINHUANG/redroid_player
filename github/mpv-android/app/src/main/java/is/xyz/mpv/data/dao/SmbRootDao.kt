package `is`.xyz.mpv.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import `is`.xyz.mpv.data.entity.SmbRootEntity

@Dao
interface SmbRootDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(root: SmbRootEntity): Long

    @Update
    suspend fun update(root: SmbRootEntity)

    @Delete
    suspend fun delete(root: SmbRootEntity)

    @Query("SELECT * FROM smb_root WHERE id = :id")
    suspend fun getById(id: Long): SmbRootEntity?

    @Query("SELECT * FROM smb_root ORDER BY sortOrder ASC")
    suspend fun getAll(): List<SmbRootEntity>
}
