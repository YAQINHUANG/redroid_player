package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FilmstripThumbnailWorkerTest {

    @Test
    fun enqueue_decodesSlots_andInvokesOnFrame() {
        val bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val source = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, dimension: Int): Bitmap? = bmp
        }
        val executor = Executors.newSingleThreadExecutor()
        val worker = FilmstripThumbnailWorker(source, executor)
        val frames = mutableListOf<Long>()
        val done = CountDownLatch(1)
        val slots = listOf(
            ThumbSlot(timeBucketSec = 10, tCenter = 10.5),
            ThumbSlot(timeBucketSec = 11, tCenter = 11.5)
        )
        worker.enqueue("file:///tmp/a.mkv", slots, { slot, b ->
            if (b != null) frames.add(slot.timeBucketSec)
        }, { done.countDown() })
        assertTrue(awaitWithMainIdle(done))
        assertEquals(listOf(10L, 11L), frames)
        worker.release()
        executor.shutdownNow()
    }

    @Test
    fun cancel_dropsLateResults() {
        val block = CountDownLatch(1)
        val entered = CountDownLatch(1)
        val source = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, dimension: Int): Bitmap? {
                entered.countDown()
                block.await(3, TimeUnit.SECONDS)
                return Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        val worker = FilmstripThumbnailWorker(source, executor)
        var frameCount = 0
        val done = CountDownLatch(1)
        worker.enqueue(
            "file:///tmp/a.mkv",
            listOf(ThumbSlot(1, 1.5)),
            { _, _ -> frameCount++ },
            { done.countDown() }
        )
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        worker.cancel()
        block.countDown()
        awaitWithMainIdle(done)
        assertEquals(0, frameCount)
        worker.release()
        executor.shutdownNow()
    }

    private fun awaitWithMainIdle(latch: CountDownLatch, timeoutMs: Long = 3000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (latch.await(20, TimeUnit.MILLISECONDS)) {
                shadowOf(Looper.getMainLooper()).idle()
                return true
            }
        }
        return false
    }
}
