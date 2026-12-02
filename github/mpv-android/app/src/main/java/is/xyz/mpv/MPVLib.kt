package `is`.xyz.mpv

import android.content.Context
import android.graphics.Bitmap
import android.view.Surface

// Wrapper for native library

@Suppress("unused")
object MPVLib {
    init {
        val libs = arrayOf("mpv", "player")
        for (lib in libs) {
            System.loadLibrary(lib)
        }
    }

    external fun create(appctx: Context)
    external fun init(instanceOwnerId: Long = 0L)
    external fun destroy()
    external fun attachSurface(surface: Surface)
    external fun detachSurface()

    external fun command(cmd: Array<out String>)

    /** Executes a command synchronously and returns mpv's result code. */
    external fun commandWithStatus(cmd: Array<out String>): Int

    /** Submits a seek only while this native playlist entry owns playback. */
    external fun seekForEntry(entryId: Long, entryEpoch: Long, command: Array<out String>, replyId: Long): Int
    external fun playbackEntryEpoch(): Long

    /** Queues a command. A negative return is an immediate error without a reply event. */
    external fun commandAsync(cmd: Array<out String>, replyId: Long): Int

    /** Arguments after loadfile. Returns mpv's playlist entry ID, or 0 when no receipt exists. */
    external fun loadFileWithEntryId(args: Array<out String>): Long

    external fun setOptionString(name: String, value: String): Int

    external fun grabThumbnail(dimension: Int): Bitmap?

    // 第二 mpv 无头实例（缩略图抽帧专用，独立于主播放器 g_mpv）
    external fun thumbCreate(appctx: Context): Int
    external fun thumbInit(): Int
    external fun thumbDestroy()
    external fun thumbCancel()
    external fun thumbLoadFile(uri: String): Int
    external fun thumbSeekAndGrab(tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap?

    external fun getPropertyInt(property: String): Int?
    external fun setPropertyInt(property: String, value: Int)
    external fun getPropertyDouble(property: String): Double?
    external fun setPropertyDouble(property: String, value: Double)
    external fun getPropertyBoolean(property: String): Boolean?
    external fun setPropertyBoolean(property: String, value: Boolean)
    external fun getPropertyString(property: String): String?
    external fun setPropertyString(property: String, value: String)

    external fun observeProperty(property: String, format: Int)

    external fun smbSetConfig(host: String, port: Int, user: String, pass: String, share: String)
    external fun smbTestConnection(host: String, port: Int, user: String, pass: String, share: String): Boolean
    external fun smbGetLastError(): String?

    // V1 多根管理：添加/移除 SMB 根配置到 Native 映射表
    external fun smbAddRoot(rootId: Long, host: String, port: Int, user: String, pass: String, share: String, subpath: String): Int
    external fun smbRemoveRoot(rootId: Long)
    external fun smbSetRecoveryDirectory(appctx: Context): Int
    // 目录枚举/属性：成功返回数组/对象；失败返回 {"errorCode":N}，兼容旧 Native 时才查询 smbGetLastError。
    external fun smbListDir(rootId: Long, path: String): String?
    external fun smbStat(rootId: Long, path: String): String?
    external fun smbSha256(rootId: Long, path: String): String?
    // 文件操作：返回错误码（0=成功，非 0 见 SmbErrorCode）
    external fun smbRename(rootId: Long, oldPath: String, newPath: String): Int
    external fun smbUnlink(rootId: Long, path: String): Int
    external fun smbRmdir(rootId: Long, path: String): Int
    external fun smbMkdir(rootId: Long, path: String): Int
    external fun smbMoveToTrash(rootId: Long, path: String, trashPath: String): Int
    external fun smbRestoreFromTrash(rootId: Long, trashPath: String, origPath: String): Int
    external fun smbPurgeFromTrash(rootId: Long, trashPath: String, isDirectory: Boolean): Int
    external fun smbVerifyTrash(rootId: Long, trashRelPath: String): Int
    // B7 防护：获取当前正在播放的文件 URI，删除前比对
    external fun smbGetActivePlayPath(): String?
    external fun smbSetActivePlayPath(ownerId: Long, uri: String?)
    // V1.5 文件复制：dst→bak→tmp→dst；单次返回 code/committed/residualPaths JSON。
    // copyToken 与取消绑定；传输态立即中断，提交态不打断原子事务。
    external fun smbCopyFileResult(srcRootId: Long, srcPath: String, dstRootId: Long, dstPath: String, overwrite: Int, copyToken: Long): String?
    external fun smbCancelCopy(copyToken: Long)
    // V1.5 当前拷贝进度（已传输字节 / 总字节），无拷贝进行时为上次结果
    external fun smbGetCopyProgress(): Long
    external fun smbGetCopyTotal(): Long

    // V1.8 SMB 归档：密码仅以临时 CharArray 传入，不写入任务或配置。
    external fun smbInspectArchive(rootId: Long, archivePath: String, volumePaths: Array<String>, password: CharArray?, token: Long): String?
    external fun smbVerifyArchivePassword(
        rootId: Long, archivePath: String, volumePaths: Array<String>, indices: IntArray,
        password: CharArray, token: Long
    ): String?
    external fun smbClearArchivePasswordCancellation(token: Long)
    external fun smbExtractArchive(
        rootId: Long,
        archivePath: String,
        dstDirectory: String,
        sourceIndices: IntArray,
        sourceRawPaths: Array<String>,
        sourceRelativePaths: Array<String>,
        sourceTypes: IntArray,
        sourceEncryptedFlags: IntArray,
        sourceUnpackedSizes: LongArray,
        sourcePackedSizes: LongArray,
        volumePaths: Array<String>,
        volumeTypes: IntArray,
        volumeSizes: LongArray,
        volumeFileIdentities: Array<String>,
        volumeStorageIdentities: Array<String>,
        volumeMtimeFlags: IntArray,
        volumeMtimeTicks: LongArray,
        volumeChangeTimeFlags: IntArray,
        volumeChangeTimeTicks: LongArray,
        directoryPaths: Array<String>,
        directoryPresences: IntArray,
        directoryTypes: IntArray,
        directoryFileIdentities: Array<String>,
        directoryStorageIdentities: Array<String>,
        targetIndices: IntArray,
        targetPaths: Array<String>,
        targetModes: IntArray,
        targetPresences: IntArray,
        targetTypes: IntArray,
        targetSizes: LongArray,
        targetFileIdentities: Array<String>,
        targetStorageIdentities: Array<String>,
        targetMtimeFlags: IntArray,
        targetMtimeTicks: LongArray,
        targetChangeTimeFlags: IntArray,
        targetChangeTimeTicks: LongArray,
        password: CharArray?,
        token: Long
    ): String?
    external fun smbCancelArchive(token: Long)
    external fun smbGetArchiveProgress(): Long
    external fun smbGetArchiveTotal(): Long
    external fun smbReadText(
        rootId: Long,
        path: String,
        parentDirectoryIndex: String,
        parentStorageIdentity: String?
    ): ByteArray?
    external fun smbSaveText(
        rootId: Long,
        path: String,
        bytes: ByteArray,
        expectedVersion: ByteArray,
        forceVersion: ByteArray?,
        recoverySessionEpoch: Long,
        recoveryGeneration: Long,
        recoveryToken: String,
        parentDirectoryIndex: String,
        parentStorageIdentity: String?
    ): ByteArray?
    external fun smbWriteRecoveryMarker(
        rootId: Long,
        directory: String,
        token: String,
        sessionEpoch: Long,
        generation: Long,
        kind: Int,
        phase: Int,
        storageIdentity: String,
        temporaryPaths: Array<String>,
        finalPaths: Array<String>,
        backupPaths: Array<String>,
        typeValues: IntArray,
        completeFlags: IntArray,
        hadOriginalFlags: IntArray,
        sizes: LongArray,
        mtimeTicks: LongArray,
        changeTimeTicks: LongArray,
        fileIdentities: Array<String>,
        sha256s: Array<String>,
        originalSizes: LongArray,
        originalMtimeTicks: LongArray,
        originalChangeTimeTicks: LongArray,
        originalFileIdentities: Array<String>,
        originalSha256s: Array<String>,
        storageIdentities: Array<String>,
        parentDirectoryIndex: String,
        parentStorageIdentity: String
    ): String?
    external fun smbRemoveRecoveryMarker(
        rootId: Long,
        directory: String,
        token: String,
        parentDirectoryIndex: String,
        parentStorageIdentity: String
    ): Int
    external fun smbRecoverRecovery(
        rootId: Long,
        directory: String,
        token: String,
        sessionEpoch: Long,
        generation: Long,
        kind: Int,
        phase: Int,
        storageIdentity: String,
        markerSha256: String,
        parentDirectoryIndex: String,
        parentStorageIdentity: String
    ): String?
    external fun smbCreateArchive(
        rootId: Long,
        sourcePaths: Array<String>,
        archivePaths: Array<String>,
        typeValues: IntArray,
        sizes: LongArray,
        mtimeTicks: LongArray,
        changeTimeTicks: LongArray,
        fileIdentities: Array<String>,
        storageIdentities: Array<String>,
        parentDirectoryIndex: String,
        parentStorageIdentity: String?,
        outputPaths: Array<String>,
        method: Int,
        volumeSize: Long,
        encryptHeaders: Boolean,
        overwrite: Boolean,
        password: CharArray?,
        recoverySessionEpoch: Long,
        recoveryGeneration: Long,
        recoveryToken: String,
        token: Long
    ): String?

    private val observers = mutableListOf<EventObserver>()

    @JvmStatic
    fun addObserver(o: EventObserver) {
        synchronized(observers) {
            observers.add(o)
        }
    }

    @JvmStatic
    fun removeObserver(o: EventObserver) {
        synchronized(observers) {
            observers.remove(o)
        }
    }

    @JvmStatic
    fun eventProperty(property: String, value: Long) {
        synchronized(observers) {
            for (o in observers)
                o.eventProperty(property, value)
        }
    }

    @JvmStatic
    fun eventProperty(property: String, value: Boolean) {
        synchronized(observers) {
            for (o in observers)
                o.eventProperty(property, value)
        }
    }

    @JvmStatic
    fun eventProperty(property: String, value: Double) {
        synchronized(observers) {
            for (o in observers)
                o.eventProperty(property, value)
        }
    }

    @JvmStatic
    fun eventProperty(property: String, value: String) {
        synchronized(observers) {
            for (o in observers)
                o.eventProperty(property, value)
        }
    }

    @JvmStatic
    fun eventProperty(property: String) {
        synchronized(observers) {
            for (o in observers)
                o.eventProperty(property)
        }
    }

    @JvmStatic
    fun event(eventId: Int) {
        synchronized(observers) {
            for (o in observers)
                o.event(eventId)
        }
    }

    @JvmStatic
    fun eventCommandReply(replyId: Long, error: Int) {
        synchronized(observers) {
            for (o in observers)
                o.eventCommandReply(replyId, error)
        }
    }

    @JvmStatic
    fun eventShutdown(instanceOwnerId: Long) {
        synchronized(observers) {
            for (o in observers)
                o.eventShutdown(instanceOwnerId)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun eventStartFile(entryId: Long, entryEpoch: Long = 0L) {
        synchronized(observers) {
            for (o in observers)
                o.eventStartFile(entryId, entryEpoch)
        }
    }

    @JvmStatic
    fun eventPlaybackEntry(entryId: Long, eventId: Int) {
        synchronized(observers) {
            for (o in observers)
                o.eventPlaybackEntry(entryId, eventId)
        }
    }

    @JvmStatic
    fun eventEndFile(entryId: Long, reason: Int, insertedId: Long, insertedCount: Int) {
        synchronized(observers) {
            for (o in observers)
                o.eventEndFile(entryId, reason, insertedId, insertedCount)
        }
    }

    private val log_observers = mutableListOf<LogObserver>()

    @JvmStatic
    fun addLogObserver(o: LogObserver) {
        synchronized(log_observers) {
            log_observers.add(o)
        }
    }

    @JvmStatic
    fun removeLogObserver(o: LogObserver) {
        synchronized(log_observers) {
            log_observers.remove(o)
        }
    }

    @JvmStatic
    fun logMessage(prefix: String, level: Int, text: String) {
        synchronized(log_observers) {
            for (o in log_observers)
                o.logMessage(prefix, level, text)
        }
    }

    interface EventObserver {
        fun eventProperty(property: String)
        fun eventProperty(property: String, value: Long)
        fun eventProperty(property: String, value: Boolean)
        fun eventProperty(property: String, value: String)
        fun eventProperty(property: String, value: Double)
        fun event(eventId: Int)
        fun eventCommandReply(replyId: Long, error: Int) {
            event(MpvEvent.MPV_EVENT_COMMAND_REPLY)
        }
        fun eventShutdown(instanceOwnerId: Long) {
            event(MpvEvent.MPV_EVENT_SHUTDOWN)
        }
        fun eventStartFile(entryId: Long) {
            event(MpvEvent.MPV_EVENT_START_FILE)
        }
        fun eventStartFile(entryId: Long, entryEpoch: Long) = eventStartFile(entryId)
        fun eventPlaybackEntry(entryId: Long, eventId: Int) {
            event(eventId)
        }
        fun eventEndFile(entryId: Long, reason: Int, insertedId: Long, insertedCount: Int) {
            event(MpvEvent.MPV_EVENT_END_FILE)
        }
    }

    interface LogObserver {
        fun logMessage(prefix: String, level: Int, text: String)
    }

    object MpvFormat {
        const val MPV_FORMAT_NONE: Int = 0
        const val MPV_FORMAT_STRING: Int = 1
        const val MPV_FORMAT_OSD_STRING: Int = 2
        const val MPV_FORMAT_FLAG: Int = 3
        const val MPV_FORMAT_INT64: Int = 4
        const val MPV_FORMAT_DOUBLE: Int = 5
        const val MPV_FORMAT_NODE: Int = 6
        const val MPV_FORMAT_NODE_ARRAY: Int = 7
        const val MPV_FORMAT_NODE_MAP: Int = 8
        const val MPV_FORMAT_BYTE_ARRAY: Int = 9
    }

    object MpvEvent {
        const val MPV_EVENT_NONE: Int = 0
        const val MPV_EVENT_SHUTDOWN: Int = 1
        const val MPV_EVENT_LOG_MESSAGE: Int = 2
        const val MPV_EVENT_GET_PROPERTY_REPLY: Int = 3
        const val MPV_EVENT_SET_PROPERTY_REPLY: Int = 4
        const val MPV_EVENT_COMMAND_REPLY: Int = 5
        const val MPV_EVENT_START_FILE: Int = 6
        const val MPV_EVENT_END_FILE: Int = 7
        const val MPV_END_FILE_REASON_EOF: Int = 0
        const val MPV_END_FILE_REASON_STOP: Int = 2
        const val MPV_END_FILE_REASON_ERROR: Int = 4
        const val MPV_END_FILE_REASON_REDIRECT: Int = 5
        const val MPV_EVENT_FILE_LOADED: Int = 8
        @Deprecated("")
        const val MPV_EVENT_IDLE: Int = 11
        @Deprecated("")
        const val MPV_EVENT_TICK: Int = 14
        const val MPV_EVENT_CLIENT_MESSAGE: Int = 16
        const val MPV_EVENT_VIDEO_RECONFIG: Int = 17
        const val MPV_EVENT_AUDIO_RECONFIG: Int = 18
        const val MPV_EVENT_SEEK: Int = 20
        const val MPV_EVENT_PLAYBACK_RESTART: Int = 21
        const val MPV_EVENT_PROPERTY_CHANGE: Int = 22
        const val MPV_EVENT_QUEUE_OVERFLOW: Int = 24
        const val MPV_EVENT_HOOK: Int = 25
    }

    object MpvLogLevel {
        const val MPV_LOG_LEVEL_NONE: Int = 0
        const val MPV_LOG_LEVEL_FATAL: Int = 10
        const val MPV_LOG_LEVEL_ERROR: Int = 20
        const val MPV_LOG_LEVEL_WARN: Int = 30
        const val MPV_LOG_LEVEL_INFO: Int = 40
        const val MPV_LOG_LEVEL_V: Int = 50
        const val MPV_LOG_LEVEL_DEBUG: Int = 60
        const val MPV_LOG_LEVEL_TRACE: Int = 70
    }
}
