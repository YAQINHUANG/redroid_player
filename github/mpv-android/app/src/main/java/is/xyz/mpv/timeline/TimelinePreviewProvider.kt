package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper

interface TimelinePreviewProvider {
    fun request(gen: Long, t: Double, outSize: Int, cb: (gen: Long, bitmap: Bitmap?) -> Unit)
    /** 不 seek，抓取主实例当前帧（Scrub 按下时铺底，避免遮罩空窗黑闪）。 */
    fun grabCurrent(outSize: Int, cb: (bitmap: Bitmap?) -> Unit)
    fun cancelAll()
    fun release()
}

/** 立即空回调；UI 保留最近帧，禁止黑闪。Scrub 预览走主 Surface，不截图。 */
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
