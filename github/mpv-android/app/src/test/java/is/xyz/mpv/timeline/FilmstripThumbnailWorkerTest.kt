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
import org.junit.Assert.assertFalse
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FilmstripThumbnailWorkerTest {

    @Test
    fun enqueue_passesFinalOutputBoxToSource() {
        val receivedWidth = AtomicInteger(0)
        val receivedHeight = AtomicInteger(0)
        val source = object : FilmstripFrameSource {
            override fun decode(
                uri: String,
                tSec: Double,
                maxWidth: Int,
                maxHeight: Int
            ): Bitmap? {
                receivedWidth.set(maxWidth)
                receivedHeight.set(maxHeight)
                return Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        val worker = FilmstripThumbnailWorker(source, executor)
        val done = CountDownLatch(1)

        worker.enqueue(
            "file:///tmp/a.mkv",
            listOf(ThumbSlot(timeBucketSec = 10, tCenter = 10.5)),
            { _, _ -> },
            { done.countDown() }
        )

        assertTrue(awaitWithMainIdle(done))
        assertEquals(TimelineThumbnailKeys.OUT_W, receivedWidth.get())
        assertEquals(TimelineThumbnailKeys.OUT_H, receivedHeight.get())
        worker.release()
        executor.shutdownNow()
    }

    @Test
    fun enqueue_decodesSlots_andInvokesOnFrame() {
        val bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val source = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? = bmp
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
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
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

    @Test
    fun cancel_interruptsPendingSourceDecode() {
        val decodeEntered = CountDownLatch(1)
        val allowDecodeToFinish = CountDownLatch(1)
        val cancelCalled = CountDownLatch(1)
        val source = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                decodeEntered.countDown()
                allowDecodeToFinish.await(3, TimeUnit.SECONDS)
                return null
            }

            override fun cancelPending() {
                cancelCalled.countDown()
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        val worker = FilmstripThumbnailWorker(source, executor)
        worker.enqueue(
            "file:///tmp/a.mkv",
            listOf(ThumbSlot(1, 1.5)),
            { _, _ -> },
            {}
        )

        assertTrue(decodeEntered.await(3, TimeUnit.SECONDS))
        worker.cancel()

        assertTrue("取消必须立即传递到在途解码源", cancelCalled.await(1, TimeUnit.SECONDS))
        allowDecodeToFinish.countDown()
        worker.release()
        executor.shutdownNow()
    }

    @Test
    fun cancelNotifiesQuiescenceOnlyAfterInFlightDecodeAndSessionRelease() {
        val decodeEntered = CountDownLatch(1)
        val allowDecodeToFinish = CountDownLatch(1)
        val sessionReleased = CountDownLatch(1)
        val decoding = AtomicBoolean(false)
        val releasedDuringDecode = AtomicBoolean(false)
        val source = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                decoding.set(true)
                decodeEntered.countDown()
                try {
                    allowDecodeToFinish.await(3, TimeUnit.SECONDS)
                } finally {
                    decoding.set(false)
                }
                return null
            }

            override fun releaseSession() {
                releasedDuringDecode.set(decoding.get())
                sessionReleased.countDown()
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        val worker = FilmstripThumbnailWorker(source, executor)
        worker.enqueue(
            "nassmb://smb/r1/a.mkv",
            listOf(ThumbSlot(1, 1.5)),
            { _, _ -> },
            {}
        )

        assertTrue(decodeEntered.await(3, TimeUnit.SECONDS))
        val quiesced = CountDownLatch(1)
        worker.cancelAndNotifyQuiesced { quiesced.countDown() }

        assertFalse("取消确认不得早于在途 decode 退出", quiesced.await(100, TimeUnit.MILLISECONDS))
        allowDecodeToFinish.countDown()
        assertTrue("必须在源会话释放后确认静默", quiesced.await(3, TimeUnit.SECONDS))
        assertTrue(sessionReleased.await(3, TimeUnit.SECONDS))
        assertFalse("不得在 decode 仍运行时释放会话", releasedDuringDecode.get())

        worker.release()
        executor.shutdownNow()
    }

    @Test
    fun release_doesNotReleaseSourceWhileDecodeIsRunning() {
        val decodeEntered = CountDownLatch(1)
        val allowDecodeToFinish = CountDownLatch(1)
        val sourceReleased = CountDownLatch(1)
        val sourceDestroyed = CountDownLatch(1)
        val decoding = AtomicBoolean(false)
        val releasedDuringDecode = AtomicBoolean(false)
        val destroyedDuringDecode = AtomicBoolean(false)
        val source = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                decoding.set(true)
                decodeEntered.countDown()
                allowDecodeToFinish.await(3, TimeUnit.SECONDS)
                decoding.set(false)
                return null
            }

            override fun releaseSession() {
                releasedDuringDecode.set(decoding.get())
                sourceReleased.countDown()
            }

            override fun destroy() {
                destroyedDuringDecode.set(decoding.get())
                sourceDestroyed.countDown()
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        val worker = FilmstripThumbnailWorker(source, executor)
        worker.enqueue(
            "file:///tmp/a.mkv",
            listOf(ThumbSlot(1, 1.5)),
            { _, _ -> },
            {}
        )

        assertTrue(decodeEntered.await(3, TimeUnit.SECONDS))
        worker.release()

        assertEquals(false, sourceReleased.await(100, TimeUnit.MILLISECONDS))
        assertEquals(false, sourceDestroyed.await(100, TimeUnit.MILLISECONDS))
        allowDecodeToFinish.countDown()
        assertTrue(sourceReleased.await(3, TimeUnit.SECONDS))
        assertTrue(sourceDestroyed.await(3, TimeUnit.SECONDS))
        assertEquals(false, releasedDuringDecode.get())
        assertEquals(false, destroyedDuringDecode.get())
        executor.shutdownNow()
    }

    @Test
    fun releaseAndWait_waitsForSourceDestroy() {
        val decodeEntered = CountDownLatch(1)
        val allowDecodeToFinish = CountDownLatch(1)
        val sourceDestroyed = CountDownLatch(1)
        val waitFinished = CountDownLatch(1)
        val source = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                decodeEntered.countDown()
                allowDecodeToFinish.await(3, TimeUnit.SECONDS)
                return null
            }

            override fun destroy() {
                sourceDestroyed.countDown()
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        val worker = FilmstripThumbnailWorker(source, executor)
        worker.enqueue(
            "file:///tmp/a.mkv",
            listOf(ThumbSlot(1, 1.5)),
            { _, _ -> },
            {}
        )

        assertTrue(decodeEntered.await(3, TimeUnit.SECONDS))
        Thread {
            worker.releaseAndWait()
            waitFinished.countDown()
        }.start()

        assertEquals(false, waitFinished.await(100, TimeUnit.MILLISECONDS))
        allowDecodeToFinish.countDown()
        assertTrue(sourceDestroyed.await(3, TimeUnit.SECONDS))
        assertTrue(waitFinished.await(3, TimeUnit.SECONDS))
        executor.shutdownNow()
    }

    @Test
    fun cancelAndWait_waitsForSourceReleaseWithoutDestroy() {
        val decodeEntered = CountDownLatch(1)
        val allowDecodeToFinish = CountDownLatch(1)
        val sourceReleased = CountDownLatch(1)
        val sourceDestroyed = AtomicBoolean(false)
        val waitFinished = CountDownLatch(1)
        val source = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                decodeEntered.countDown()
                allowDecodeToFinish.await(3, TimeUnit.SECONDS)
                return null
            }

            override fun cancelPending() {
                allowDecodeToFinish.countDown()
            }

            override fun releaseSession() {
                sourceReleased.countDown()
            }

            override fun destroy() {
                sourceDestroyed.set(true)
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        val worker = FilmstripThumbnailWorker(source, executor)
        worker.enqueue(
            "nassmb://smb/r1/a.mkv",
            listOf(ThumbSlot(1, 1.5)),
            { _, _ -> },
            {},
        )
        assertTrue(decodeEntered.await(3, TimeUnit.SECONDS))

        val reflectedMethod = worker.javaClass.methods.firstOrNull {
            it.name == "cancelAndWait" && it.parameterCount == 0
        }
        assertTrue("缺少 cancelAndWait，删除前无法等待抽帧源退出", reflectedMethod != null)
        val method = checkNotNull(reflectedMethod)
        Thread {
            method.invoke(worker)
            waitFinished.countDown()
        }.start()

        assertTrue(sourceReleased.await(3, TimeUnit.SECONDS))
        assertTrue(waitFinished.await(3, TimeUnit.SECONDS))
        assertEquals(false, sourceDestroyed.get())
        worker.release()
        executor.shutdownNow()
    }

    @Test
    fun cancelAndWait_timeoutDoesNotBlockCallerForever() {
        val decodeEntered = CountDownLatch(1)
        val allowDecodeToFinish = CountDownLatch(1)
        val source = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                decodeEntered.countDown()
                allowDecodeToFinish.await(3, TimeUnit.SECONDS)
                return null
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        val worker = FilmstripThumbnailWorker(source, executor)
        worker.enqueue("nassmb://smb/r1/a.mkv", listOf(ThumbSlot(1, 1.5)), { _, _ -> }, {})
        assertTrue(decodeEntered.await(3, TimeUnit.SECONDS))

        val method = worker.javaClass.methods.firstOrNull {
            it.name == "cancelAndWait" &&
                it.parameterTypes.contentEquals(arrayOf(Long::class.javaPrimitiveType))
        }
        assertTrue("缺少有界 cancelAndWait，删除确认可能无界等待", method != null)
        val released = checkNotNull(method).invoke(worker, 100L) as Boolean

        assertEquals(false, released)
        allowDecodeToFinish.countDown()
        worker.release()
        executor.shutdownNow()
    }

    @Test
    fun defaultExecutor_serializesOldDestroyBeforeNewWorkerDecode() {
        val firstDecodeEntered = CountDownLatch(1)
        val allowFirstDecodeToFinish = CountDownLatch(1)
        val firstDestroyed = CountDownLatch(1)
        val secondDecodeEntered = CountDownLatch(1)
        val firstSource = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                firstDecodeEntered.countDown()
                allowFirstDecodeToFinish.await(3, TimeUnit.SECONDS)
                return null
            }

            override fun destroy() {
                firstDestroyed.countDown()
            }
        }
        val secondSource = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                secondDecodeEntered.countDown()
                return null
            }
        }
        val firstWorker = FilmstripThumbnailWorker(firstSource)
        val secondWorker = FilmstripThumbnailWorker(secondSource)
        firstWorker.enqueue(
            "file:///tmp/first.mkv",
            listOf(ThumbSlot(1, 1.5)),
            { _, _ -> },
            {}
        )
        assertTrue(firstDecodeEntered.await(3, TimeUnit.SECONDS))

        firstWorker.release()
        secondWorker.enqueue(
            "file:///tmp/second.mkv",
            listOf(ThumbSlot(2, 2.5)),
            { _, _ -> },
            {}
        )

        assertEquals(
            "新 Activity 不得在旧实例销毁前访问进程级 g_thumb",
            false,
            secondDecodeEntered.await(150, TimeUnit.MILLISECONDS)
        )
        allowFirstDecodeToFinish.countDown()
        assertTrue(firstDestroyed.await(3, TimeUnit.SECONDS))
        assertTrue(secondDecodeEntered.await(3, TimeUnit.SECONDS))
        secondWorker.release()
    }

    @Test
    fun enqueueDuringRelease_keepsNewBatchAndSuppressesOldDone() {
        val releasing = CountDownLatch(1)
        val finishRelease = CountDownLatch(1)
        val newDone = CountDownLatch(1)
        val releases = AtomicInteger()
        val decoded = mutableListOf<String>()
        val completed = mutableListOf<String>()
        val source = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                decoded.add(uri)
                return null
            }

            override fun releaseSession() {
                if (releases.incrementAndGet() == 1) {
                    releasing.countDown()
                    finishRelease.await(3, TimeUnit.SECONDS)
                }
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        val worker = FilmstripThumbnailWorker(source, executor)
        val slots = listOf(ThumbSlot(1, 1.5))
        try {
            worker.enqueue("file:///old", slots, { _, _ -> }, { completed.add("old") })
            assertTrue(releasing.await(3, TimeUnit.SECONDS))
            worker.enqueue("file:///new", slots, { _, _ -> }, {
                completed.add("new")
                newDone.countDown()
            })
            finishRelease.countDown()

            assertTrue(awaitWithMainIdle(newDone))
            assertEquals(listOf("file:///old", "file:///new"), decoded)
            assertEquals(listOf("new"), completed)
        } finally {
            finishRelease.countDown()
            worker.release()
            executor.shutdown()
        }
    }

    @Test
    fun failedNativeRelease_isNotReportedAsQuiescent() {
        val inDecode = CountDownLatch(1)
        val allowDecode = CountDownLatch(1)
        val source = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                inDecode.countDown()
                allowDecode.await(3, TimeUnit.SECONDS)
                return null
            }

            override fun cancelPending() { allowDecode.countDown() }
            override fun releaseSession() { error("synthetic stop failure") }
        }
        val executor = Executors.newSingleThreadExecutor()
        val worker = FilmstripThumbnailWorker(source, executor)
        try {
            worker.enqueue("file:///synthetic", listOf(ThumbSlot(1, 1.5)), { _, _ -> }, {})
            assertTrue(inDecode.await(3, TimeUnit.SECONDS))
            assertFalse(worker.cancelAndWait(2_000L))
        } finally {
            allowDecode.countDown()
            worker.release()
            executor.shutdown()
        }
    }

    @Test
    fun retryOfFailedRelease_reportsExactlyOneConfirmedResult() {
        var releases = 0
        val source = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? = null

            override fun releaseSession() {
                if (++releases == 1) error("synthetic first stop failure")
            }
        }
        val worker = FilmstripThumbnailWorker(source, java.util.concurrent.Executor { it.run() })
        try {
            worker.enqueue("file:///synthetic", listOf(ThumbSlot(1, 1.5)), { _, _ -> }, {})
            val confirmations = mutableListOf<Boolean>()
            worker.cancelAndNotifyQuiesced { confirmations.add(it) }
            assertEquals(2, releases)
            assertEquals(listOf(true), confirmations)
        } finally {
            worker.release()
        }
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
