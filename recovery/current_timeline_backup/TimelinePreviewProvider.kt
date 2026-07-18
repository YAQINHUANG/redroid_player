package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper

interface TimelinePreviewProvider {
    fun request(gen: Long, t: Double, outSize: Int, cb: (gen: Long, bitmap: Bitmap?) -> Unit)
    fun grabCurrent(outSize: Int, cb: (bitmap: Bitmap?) -> Unit)
    fun cancelAll()
    fun release()
}

/**
 * 空预览实现：Scrub 预览改由主播放器真实 Surface 承担，禁止 screenshot-raw / grabThumbnail。
 * 保留接口供未来独立缩略图来源接入；时间线拖动路径不得调用本接口。
 */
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
