package `is`.xyz.mpv.archive

import `is`.xyz.mpv.BuildConfig
import `is`.xyz.mpv.MpvApp
import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbRecoveryRecord
import `is`.xyz.mpv.smb.SmbWireFileType
import java.io.Closeable
import java.security.SecureRandom

/** 仅 QA 工件内、本轮进程内的一次 marker 尾字节故障；不导出路径写接口。 */
object ArchiveQaControl {
    init {
        System.loadLibrary("mpv")
        System.loadLibrary("player")
    }

    fun openSession(ownedDirectory: String): Session {
        check(BuildConfig.DEBUG) { "仅调试 QA 工件可建立故障会话" }
        val bytes = ByteArray(16).also(SecureRandom()::nextBytes)
        val owner = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        bytes.fill(0)
        check(nativeBeginSession(owner, ownedDirectory)) { "QA 会话身份或隔离目录无效" }
        return Session(owner, ownedDirectory)
    }

    class Session internal constructor(
        private val owner: String,
        private val ownedDirectory: String
    ) : Closeable {
        private var closed = false

        @Synchronized
        fun armMarkerTamper(record: SmbRecoveryRecord, marker: SmbEntry, ttlMs: Long = 2_000L): String {
            check(!closed) { "QA 会话已结束" }
            require(record.directory == ownedDirectory && ttlMs in 1L..5_000L) { "QA 目标或时限无效" }
            val registry = checkNotNull(MpvApp.recoveryRegistryOrNull()) { "可信恢复记录不可读" }.load()
            check(registry.code == SmbErrorCode.OK && record in registry.records) { "目标不是本轮可信恢复记录" }
            require(marker.wireType == SmbWireFileType.REGULAR_FILE && marker.fileIdentity.available &&
                marker.storageIdentity == record.storageIdentity && marker.size in 1L..2_097_152L
            ) { "marker 身份无效" }
            return checkNotNull(nativeArmMarkerTamper(
                owner, record.rootId, record.directory, record.token, record.sessionEpoch,
                record.generation, record.kind.wireValue, record.phase.wireValue,
                record.storageIdentity, record.markerSha256, record.targetIndexHex,
                marker.fileIdentity.indexHex, marker.size, ttlMs
            )) { "QA 能力未获准" }
        }

        @Synchronized
        fun isArmed(capability: String): Boolean = !closed && nativeIsArmed(owner, capability)

        @Synchronized
        fun revoke(capability: String) {
            if (!closed) nativeRevoke(owner, capability)
        }

        @Synchronized
        override fun close() {
            if (closed) return
            closed = true
            nativeEndSession(owner)
        }
    }

    private external fun nativeBeginSession(owner: String, ownedDirectory: String): Boolean
    private external fun nativeArmMarkerTamper(
        owner: String, rootId: Long, directory: String, token: String,
        sessionEpoch: Long, generation: Long, kind: Int, phase: Int,
        storageIdentity: String, markerSha256: String, directoryIndex: String,
        markerIndex: String, markerSize: Long, ttlMs: Long
    ): String?
    private external fun nativeIsArmed(owner: String, capability: String): Boolean
    private external fun nativeRevoke(owner: String, capability: String)
    private external fun nativeEndSession(owner: String)
}
