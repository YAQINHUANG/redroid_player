package `is`.xyz.mpv.smb

import `is`.xyz.mpv.MPVLib

// SMB Native 调用抽象层，便于单元测试注入 FakeNative
interface SmbNative {
    fun smbAddRoot(rootId: Long, host: String, port: Int, user: String, pass: String, share: String, subpath: String): Int
    fun smbRemoveRoot(rootId: Long)
    fun smbListDir(rootId: Long, path: String): String?
    fun smbStat(rootId: Long, path: String): String?
    fun smbRename(rootId: Long, oldPath: String, newPath: String): Int
    fun smbUnlink(rootId: Long, path: String): Int
    fun smbRmdir(rootId: Long, path: String): Int
    fun smbMkdir(rootId: Long, path: String): Int
    fun smbMoveToTrash(rootId: Long, path: String, trashRelPath: String): Int
    fun smbRestoreFromTrash(rootId: Long, trashPath: String, origPath: String): Int
    fun smbPurgeFromTrash(rootId: Long, trashPath: String): Int
    fun smbVerifyTrash(rootId: Long, trashRelPath: String): Int
    fun smbGetActivePlayPath(): String?
    fun smbGetLastError(): String?
    // V1.5 文件复制（分块拷贝 + 临时文件 + 原子改名，详见 smb_stream.cpp smb_copy_file）
    // overwrite=true 覆盖；false 不覆盖（竞态 EEXIST 返回 ALREADY_EXISTS=4）
    fun smbCopyFile(srcRootId: Long, srcPath: String, dstRootId: Long, dstPath: String, overwrite: Int): Int
    // V1.5 取消当前复制
    fun smbCancelCopy() {}
    // V1.5 当前拷贝进度查询（同步，读 native 全局原子量，无 IO）
    fun smbGetCopyProgress(): Long
    fun smbGetCopyTotal(): Long

    // 默认实现：委托 MPVLib JNI 调用
    object Default : SmbNative {
        override fun smbAddRoot(rootId: Long, host: String, port: Int, user: String, pass: String, share: String, subpath: String): Int =
            MPVLib.smbAddRoot(rootId, host, port, user, pass, share, subpath)
        override fun smbRemoveRoot(rootId: Long) = MPVLib.smbRemoveRoot(rootId)
        override fun smbListDir(rootId: Long, path: String): String? = MPVLib.smbListDir(rootId, path)
        override fun smbStat(rootId: Long, path: String): String? = MPVLib.smbStat(rootId, path)
        override fun smbRename(rootId: Long, oldPath: String, newPath: String): Int = MPVLib.smbRename(rootId, oldPath, newPath)
        override fun smbUnlink(rootId: Long, path: String): Int = MPVLib.smbUnlink(rootId, path)
        override fun smbRmdir(rootId: Long, path: String): Int = MPVLib.smbRmdir(rootId, path)
        override fun smbMkdir(rootId: Long, path: String): Int = MPVLib.smbMkdir(rootId, path)
        override fun smbMoveToTrash(rootId: Long, path: String, trashRelPath: String): Int = MPVLib.smbMoveToTrash(rootId, path, trashRelPath)
        override fun smbRestoreFromTrash(rootId: Long, trashPath: String, origPath: String): Int = MPVLib.smbRestoreFromTrash(rootId, trashPath, origPath)
        override fun smbPurgeFromTrash(rootId: Long, trashPath: String): Int = MPVLib.smbPurgeFromTrash(rootId, trashPath)
        override fun smbVerifyTrash(rootId: Long, trashRelPath: String): Int = MPVLib.smbVerifyTrash(rootId, trashRelPath)
        override fun smbGetActivePlayPath(): String? = MPVLib.smbGetActivePlayPath()
        override fun smbGetLastError(): String? = MPVLib.smbGetLastError()
        override fun smbCopyFile(srcRootId: Long, srcPath: String, dstRootId: Long, dstPath: String, overwrite: Int): Int =
            MPVLib.smbCopyFile(srcRootId, srcPath, dstRootId, dstPath, overwrite)
        override fun smbCancelCopy() = MPVLib.smbCancelCopy()
        override fun smbGetCopyProgress(): Long = MPVLib.smbGetCopyProgress()
        override fun smbGetCopyTotal(): Long = MPVLib.smbGetCopyTotal()
    }
}
