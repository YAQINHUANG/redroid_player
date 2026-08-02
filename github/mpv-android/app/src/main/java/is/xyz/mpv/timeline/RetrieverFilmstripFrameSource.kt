package `is`.xyz.mpv.timeline

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File
import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.KeystoreCrypto
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.smb.SmbUriBuilder
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/**
 * 本地 URI 走 MediaMetadataRetriever；nassmb 经 smbj MediaDataSource 随机读再抽帧。
 * 不触碰主 mpv Surface / MPVLib.command(seek)。
 *
 * nassmb 会话在同 URI 连续 decode 间复用；[releaseSession] 在 Worker 批次结束时调用。
 * MediaDataSource.readAt 必须串行（MMR 可能多线程回调），否则 smbj credit 等待被中断。
 */
class RetrieverFilmstripFrameSource(
    private val context: Context,
    private val encryptor: Encryptor = KeystoreCrypto,
    private val rootDao: ManualSmbRootDao = ManualSmbRootDao(context)
) : FilmstripFrameSource {

    private val sessionLock = Any()
    private var open: NassmbSession? = null

    override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
        if (uri.isEmpty()) return null
        require(maxWidth > 0 && maxHeight > 0)
        val us = (tSec.coerceAtLeast(0.0) * 1_000_000.0).toLong()
        val bitmap = when {
            uri.startsWith("nassmb://") -> decodeNassmb(uri, us)
            uri.startsWith("content://") || uri.startsWith("file://") ->
                decodeAndroidUri(Uri.parse(uri), us)
            uri.startsWith("/") -> decodeAndroidUri(Uri.fromFile(java.io.File(uri)), us)
            else -> decodeAndroidUri(Uri.parse(uri), us)
        }
        return bitmap?.let { fitInside(it, maxWidth, maxHeight) }
    }

    /** Worker 批次结束或 cancel 时关闭 SMB/MMR，释放第二路连接。 */
    override fun releaseSession() {
        synchronized(sessionLock) {
            open?.closeQuietly()
            open = null
        }
    }

    private fun decodeAndroidUri(androidUri: Uri, timeUs: Long): Bitmap? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, androidUri)
            r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (t: Throwable) {
            Log.w(TAG, "retriever local failed: ${t.javaClass.simpleName}")
            null
        } finally {
            try {
                r.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun decodeNassmb(uri: String, timeUs: Long): Bitmap? {
        return try {
            synchronized(sessionLock) {
                val sess = ensureNassmbSession(uri) ?: return null
                // 同一 retriever 上串行 getFrameAtTime；readAt 内部再加锁防 MMR 并发读。
                sess.retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "nassmb decode failed: ${t.javaClass.simpleName}: ${t.message}")
            // 会话可能已坏，下次重建
            synchronized(sessionLock) {
                open?.closeQuietly()
                open = null
            }
            null
        }
    }

    private fun fitInside(bitmap: Bitmap, maxWidth: Int, maxHeight: Int): Bitmap {
        val size = FilmstripBitmapFit.fitInsideSize(bitmap.width, bitmap.height, maxWidth, maxHeight)
        if (size.width == bitmap.width && size.height == bitmap.height) return bitmap
        val scaled = Bitmap.createScaledBitmap(bitmap, size.width, size.height, true)
        if (scaled !== bitmap && !bitmap.isRecycled) bitmap.recycle()
        return scaled
    }

    private fun ensureNassmbSession(uri: String): NassmbSession? {
        open?.takeIf { it.uri == uri }?.let { return it }
        open?.closeQuietly()
        open = null
        val (rootId, pathInShare) = SmbUriBuilder.parse(uri)
        if (rootId == null) {
            Log.w(TAG, "nassmb missing rootId")
            return null
        }
        val root = runBlocking { rootDao.getById(rootId) } ?: run {
            Log.w(TAG, "nassmb root not found")
            return null
        }
        val pass = try {
            encryptor.decrypt(root.encryptedPass)
        } catch (t: Throwable) {
            Log.w(TAG, "nassmb decrypt failed: ${t.javaClass.simpleName}")
            return null
        }
        val relPath = buildShareRelativePath(root.subpath, pathInShare)
        val config = SmbConfig.builder()
            .withTimeout(120, TimeUnit.SECONDS)
            .withSoTimeout(120, TimeUnit.SECONDS)
            .withReadTimeout(120, TimeUnit.SECONDS)
            .withTransactTimeout(120, TimeUnit.SECONDS)
            .build()
        val client = SMBClient(config)
        try {
            val conn = client.connect(root.host, root.port)
            val auth = AuthenticationContext(root.user, pass.toCharArray(), "")
            val session = conn.authenticate(auth)
            val share = session.connectShare(root.share) as DiskShare
            val file = share.openFile(
                relPath,
                EnumSet.of(AccessMask.FILE_READ_DATA, AccessMask.FILE_READ_ATTRIBUTES),
                null,
                EnumSet.of(
                    SMB2ShareAccess.FILE_SHARE_READ,
                    SMB2ShareAccess.FILE_SHARE_WRITE,
                    SMB2ShareAccess.FILE_SHARE_DELETE
                ),
                SMB2CreateDisposition.FILE_OPEN,
                null
            )
            val dataSource = SmbFileMediaDataSource(file)
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(dataSource)
            val created = NassmbSession(uri, client, conn, session, share, file, dataSource, retriever)
            open = created
            Log.d(TAG, "nassmb session open ok")
            return created
        } catch (t: Throwable) {
            Log.w(TAG, "nassmb session open failed: ${t.javaClass.simpleName}: ${t.message}")
            try {
                client.close()
            } catch (_: Throwable) {
            }
            return null
        }
    }

    private fun buildShareRelativePath(subpath: String, pathInShare: String): String {
        val a = subpath.trim('/').trim()
        val b = pathInShare.trim('/').trim()
        return when {
            a.isEmpty() -> b.replace('/', '\\')
            b.isEmpty() -> a.replace('/', '\\')
            else -> "$a\\$b".replace('/', '\\')
        }
    }

    private class NassmbSession(
        val uri: String,
        private val client: SMBClient,
        private val conn: Connection,
        private val session: Session,
        private val share: DiskShare,
        private val file: File,
        private val dataSource: SmbFileMediaDataSource,
        val retriever: MediaMetadataRetriever
    ) {
        fun closeQuietly() {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
            try {
                dataSource.close()
            } catch (_: Throwable) {
            }
            try {
                file.close()
            } catch (_: Throwable) {
            }
            try {
                share.close()
            } catch (_: Throwable) {
            }
            try {
                session.close()
            } catch (_: Throwable) {
            }
            try {
                conn.close()
            } catch (_: Throwable) {
            }
            try {
                client.close()
            } catch (_: Throwable) {
            }
        }
    }

    private class SmbFileMediaDataSource(private val file: File) : MediaDataSource() {
        private val ioLock = Any()
        private val size: Long = try {
            file.fileInformation.standardInformation.endOfFile
        } catch (_: Throwable) {
            -1L
        }

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position < 0) throw IOException("negative position")
            if (this.size >= 0 && position >= this.size) return -1
            // MMR 可能从多线程回调；smbj Connection 非线程安全，必须串行。
            synchronized(ioLock) {
                // 清除本线程中断标志，避免 smbj credit 等待被 InterruptedException 打断
                Thread.interrupted()
                val n = file.read(buffer, position, offset, size)
                return if (n <= 0) -1 else n
            }
        }

        override fun getSize(): Long = size

        override fun close() {
            // File 由 NassmbSession 关闭
        }
    }

    companion object {
        private const val TAG = "FilmstripFrame"
    }
}
