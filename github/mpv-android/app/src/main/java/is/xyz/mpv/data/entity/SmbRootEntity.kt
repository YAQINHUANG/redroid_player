package `is`.xyz.mpv.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "smb_root")
data class SmbRootEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val displayName: String,          // 用户可见名，如 "nas Movies"
    val host: String,
    val port: Int = 445,
    val user: String,
    val encryptedPass: String,        // KeystoreCrypto.encrypt(pass) 的 Base64
    val share: String,
    val subpath: String = "",         // 共享内子路径，如 "Movies"
    val trashRelativePath: String? = null,  // 同共享回收相对路径，如 ".trash"
    val trashVerified: Boolean = false,     // 回收路径能力是否验证通过
    val sortOrder: Int = 0            // 侧栏排序
)
