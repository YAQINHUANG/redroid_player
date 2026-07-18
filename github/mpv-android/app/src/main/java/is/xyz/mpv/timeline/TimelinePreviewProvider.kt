package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import `is`.xyz.mpv.MPVLib

interface TimelinePreviewProvider {
    fun request(gen: Long, t: Double, outSize: Int, cb: (gen: Long, bitmap: Bitmap?) -> Unit)
    /** 不 seek，抓取主实例当前帧（Scrub 按下时铺底，避免遮罩空窗黑闪）。 */
    fun grabCurrent(outSize: Int, cb: (bitmap: Bitmap?) -> Unit)
    fun cancelAll()
    fun release()
}

/** 立即空回调；UI 保留最近帧，禁止黑闪 */
class DisabledPreviewProvider : TimelinePreviewProvider {
    private val main = Handler(Looper.getMainLooper())
    override fun request(gen: Long, t: Double, outSize: Int, cb: (Long, Bitmap?) -> Unit) {
        main.post { cb(gen, null) }
    }
    override fun grabCurrent(outSize: Int, cb: (Bitmap?) -> Unit) {
        main.post { cb(null) }
    }
    override fun cancelAll() {}
    override fun release() {}
}

/**
 * Scrub 预览：工作线程经 Gate 做 keyframes seek + grabThumbnail。
 * 非 Scrub 填槽禁止使用本 Provider 对主实例 seek。
 *
 * 已知代价：与主实例共用会 seek 主 Surface；必须靠不透明遮罩 + 最近帧遮住跳帧黑屏。
 */
class MainGrabThumbnailProvider : TimelinePreviewProvider {
    @Volatile private var epoch: Long = 0L
    private val main = Handler(Looper.getMainLooper())

    override fun request(gen: Long, t: Double, outSize: Int, cb: (Long, Bitmap?) -> Unit) {
        val e = epoch
        MpvCommandGate.execute {
            if (e != epoch) {
                main.post { cb(gen, null) }
                return@execute
            }
            try {
                MPVLib.command(arrayOf("seek", "$t", "absolute+keyframes"))
                if (e != epoch) {
                    main.post { cb(gen, null) }
                    return@execute
                }
                val bmp = MPVLib.grabThumbnail(outSize.coerceIn(32, 160))
                // grab 后再次核对 epoch，避免 cancelAll 后迟到帧盖住 COMMITTING 遮罩纪律
                if (e != epoch) {
                    main.post { cb(gen, null) }
                    return@execute
                }
                main.post { cb(gen, bmp) }
            } catch (_: Throwable) {
                main.post { cb(gen, null) }
            }
        }
    }

    override fun grabCurrent(outSize: Int, cb: (Bitmap?) -> Unit) {
        val e = epoch
        MpvCommandGate.execute {
            if (e != epoch) {
                main.post { cb(null) }
                return@execute
            }
            try {
                val bmp = MPVLib.grabThumbnail(outSize.coerceIn(32, 160))
                if (e != epoch) {
                    main.post { cb(null) }
                    return@execute
                }
                main.post { cb(bmp) }
            } catch (_: Throwable) {
                main.post { cb(null) }
            }
        }
    }

    override fun cancelAll() {
        epoch += 1
    }

    override fun release() {
        cancelAll()
    }
}
