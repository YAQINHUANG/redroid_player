package `is`.xyz.mpv.timeline

import android.view.KeyEvent
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*

internal class CandidateReadGate(val backing: RecentDao, private val failFirst: Int = 0) :
    RecentDao by backing {
    val entered = CountDownLatch(1)
    val released = CompletableDeferred<Unit>()
    val reads = AtomicInteger()

    override suspend fun getByUri(uri: String): RecentEntity? {
        val n = reads.incrementAndGet()
        if (n <= failFirst) throw java.io.IOException("temporary read failure")
        val saved = backing.getByUri(uri)
        if (n == failFirst + 1) {
            entered.countDown()
            released.await()
        }
        return saved
    }

    fun awaitRead() =
        assertTrue("the scheduled DAO read must enter", entered.await(4, TimeUnit.SECONDS))
}

internal fun AuditScreen.forwardKey(code: Int, name: String, meta: Int = 0) {
    h.set("btnSelected", -1)
    h.binding.playbackSeekbar.clearFocus()
    val at = android.os.SystemClock.uptimeMillis()
    assertTrue(h.activity.dispatchKeyEvent(KeyEvent(at, at, KeyEvent.ACTION_DOWN, code, 0, meta)))
    assertTrue(h.activity.dispatchKeyEvent(KeyEvent(at, at, KeyEvent.ACTION_UP, code, 0, meta)))
    assertTrue("actual keydown was forwarded", listOf("keydown", name) in events())
    assertTrue("actual keyup was forwarded", listOf("keyup", name) in events())
}

internal fun AuditScreen.signalPosition(value: Double) {
    HomeLaunchMpvShadow.position = value
    fireSeekRestart()
}
