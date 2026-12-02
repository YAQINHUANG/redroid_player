package `is`.xyz.mpv.timeline

import android.view.KeyEvent
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.R
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class],
)
class Stage1InputRouteAuditTest {
    private fun key(s: AuditScreen, right: Boolean) {
        val code = if (right) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        val name = if (right) "RIGHT" else "LEFT"
        s.h.set("btnSelected", -1)
        s.h.binding.playbackSeekbar.clearFocus()
        assertTrue(s.h.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)))
        assertTrue(s.h.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)))
        assertTrue(
            "hardware event must be forwarded to mpv",
            s.events().contains(listOf("keydown", name)),
        )
    }

    private fun pendingLookup(mode: String, right: Boolean) = auditScreen {
        seed(75000)
        val real = dao()
        val entered = CountDownLatch(1)
        val release = CompletableDeferred<Unit>()
        val once = AtomicBoolean(true)
        useDao(
            object : RecentDao by real {
                override suspend fun getByUri(uri: String): RecentEntity? {
                    if (once.compareAndSet(true, false)) {
                        entered.countDown()
                        release.await()
                    }
                    return real.getByUri(uri)
                }
            }
        )
        try {
            begin(position = 20.0)
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            val landing = if (right) 25.0 else 15.0
            when (mode) {
                "key" -> {
                    key(this, right)
                    HomeLaunchMpvShadow.position = landing
                    fireSeekRestart()
                }
                "media" -> {
                    media.onSeekTo((landing * 1000).toLong())
                    drain()
                    sendUserReply()
                    fireSeekRestart()
                }
                "none" -> Unit
            }
            release.complete(Unit)
            join("historyQueryJob")
            val expected = if (mode == "none") 75.0 else landing
            println(
                "AUDIT pending key=$mode right=$right expected=$expected actual=" +
                    HomeLaunchMpvShadow.position
            )
            positionIs(expected)
        } finally {
            release.complete(Unit)
        }
    }

    @Test fun leftKeyLandingSupersedesAnOutstandingHistoryLookup() = pendingLookup("key", false)

    @Test fun rightKeyLandingSupersedesAnOutstandingHistoryLookup() = pendingLookup("key", true)

    @Test fun mediaChoiceSupersedesAnOutstandingHistoryLookup() = pendingLookup("media", false)

    @Test fun pendingBookmarkAppliesWithoutAKey() = pendingLookup("none", false)

    private fun savedAfterKey(right: Boolean, action: String) = auditScreen {
        seed(75000)
        useDao()
        begin()
        join("historyQueryJob")
        positionIs(75.0)
        val landing = if (right) 80.0 else 70.0
        key(this, right)
        HomeLaunchMpvShadow.position = landing
        fireSeekRestart()
        progress(landing, periodic = action == "tick")
        when (action) {
            "back" -> exitAndRead()
            "pause" -> pauseSave()
            "tick" -> join("historyWriteJob")
        }
        assertSaved((landing * 1000).toLong(), "hardware right=$right checkpoint=$action")
    }

    @Test fun backwardHardwareSeekPersistsOnBack() = savedAfterKey(false, "back")

    @Test fun backwardHardwareSeekPersistsOnPause() = savedAfterKey(false, "pause")

    @Test fun backwardHardwareSeekPersistsAtInterval() = savedAfterKey(false, "tick")

    @Test fun forwardHardwareSeekPersistsOnBack() = savedAfterKey(true, "back")

    private fun playlistSelection(dialog: Boolean, priorSave: Boolean, cancel: Boolean) =
        auditScreen {
            seed(45000)
            useDao()
            begin()
            join("historyQueryJob")
            positionIs(45.0)
            HomeLaunchMpvShadow.queue.addAll(
                listOf(auditPath, "/storage/emulated/0/Movies/audit-next.mkv")
            )
            HomeLaunchMpvShadow.playlistEntryIds[0] = 2L
            HomeLaunchMpvShadow.playlistEntryIds[1] = 3L
            media.onSeekTo(75000)
            drain()
            sendUserReply()
            fireSeekRestart()
            positionIs(75.0)
            if (priorSave) pauseSave()
            if (dialog) {
                val restore: () -> Unit = {}
                h.call("openPlaylistMenu", restore)
                val window = checkNotNull(ShadowDialog.getLatestDialog())
                if (cancel) window.dismiss()
                else {
                    val list = checkNotNull(window.findViewById<RecyclerView>(R.id.list))
                    val w = View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY)
                    val ht = View.MeasureSpec.makeMeasureSpec(700, View.MeasureSpec.EXACTLY)
                    list.measure(w, ht)
                    list.layout(0, 0, 800, 700)
                    assertEquals(2, list.adapter?.itemCount)
                    val row = checkNotNull(list.findViewHolderForAdapterPosition(1))
                    assertTrue(row.itemView.performClick())
                    assertFalse(window.isShowing)
                }
            } else {
                media.onSkipToNext()
                drain()
            }
            join("historyWriteJob")
            if (cancel) exitAndRead()
            else {
                HomeLaunchMpvShadow.playingIndex = 1
                h.activity.eventEndFile(2, MpvEvent.MPV_END_FILE_REASON_STOP, 0, 0)
                join("historyWriteJob")
            }
            assertSaved(75000, "playlist dialog=$dialog savedBefore=$priorSave cancelled=$cancel")
        }

    @Test
    fun selectingNextFromThePlaylistPreservesTheOutgoingPosition() =
        playlistSelection(true, false, false)

    @Test fun remoteNextPreservesTheOutgoingPosition() = playlistSelection(false, false, false)

    @Test
    fun selectingAfterAPauseWritePreservesTheOutgoingPosition() =
        playlistSelection(true, true, false)

    @Test fun dismissingTheListKeepsTheOutgoingPosition() = playlistSelection(true, false, true)
}
