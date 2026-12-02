package `is`.xyz.mpv.timeline

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class],
)
class CandidateRestoreBoundaryTest {
    private fun AuditScreen.queue(vararg paths: String) {
        HomeLaunchMpvShadow.queue.clear()
        HomeLaunchMpvShadow.queue.addAll(paths)
    }

    private fun AuditScreen.restore(bundle: Bundle, intent: Intent = Intent()) {
        h.activity.intent = intent
        val pending = checkNotNull(h.call("readSavedPlayback", bundle))
        assertEquals(
            true,
            h.call(
                "selectPlaybackRequest",
                ReflectionHelpers.getField<Any>(pending, "owner"),
                bundle,
            ),
        )
        h.set("pendingPlayback", pending)
        ReflectionHelpers.setField(
            ReflectionHelpers.getField<Any>(h.binding.player, "surfaceLifecycle"),
            "attached",
            true,
        )
        h.call("consumePendingPlayback")
        drain()
        assertTrue(
            "a fresh player actually loaded an item",
            events().any { it.firstOrNull() == "loadfile" },
        )
    }

    private fun AuditScreen.deliverFile(index: Int = 0): String {
        val loads = events().filter { it.firstOrNull() == "loadfile" }
        val load = loads[index]
        val id = HomeLaunchMpvShadow.loadReceipts[index]
        val path = load[1]
        HomeLaunchMpvShadow.currentEntryId = id
        HomeLaunchMpvShadow.playlistEntryIds[HomeLaunchMpvShadow.playingIndex] = id
        HomeLaunchMpvShadow.currentPath = path
        HomeLaunchMpvShadow.position =
            load.last().takeIf { it.startsWith("start=") }?.substringAfter('=')?.toDouble() ?: 0.0
        HomeLaunchMpvShadow.duration = 120.0
        h.activity.eventStartFile(id)
        h.activity.eventProperty("duration/full", 120.0)
        h.activity.eventPlaybackEntry(id, MpvEvent.MPV_EVENT_FILE_LOADED)
        join("historyQueryJob")
        h.activity.eventPlaybackEntry(id, MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
        drain()
        return path
    }

    private fun switching(lag: Boolean, duplicate: Boolean, change: Boolean) = run {
        val state = Bundle()
        val b = if (duplicate) auditPath else "/storage/emulated/0/Movies/queue-B.mkv"
        auditScreen {
            seed(null)
            useDao()
            begin(position = 20.0)
            join("historyQueryJob")
            queue(auditPath, b)
            HomeLaunchMpvShadow.playlistEntryIds[0] = 2
            HomeLaunchMpvShadow.playlistEntryIds[1] = 3
            if (change) {
                val req = files.selected()!!
                assertTrue(files.submit(req, false) { 3L }.name == "ACCEPTED")
                media.onSkipToNext()
                join("historyWriteJob")
                drain()
                assertTrue(
                    "native accepted the queue switch",
                    listOf("playlist-play-index", "1") in events(),
                )
                HomeLaunchMpvShadow.currentEntryId = 3
                HomeLaunchMpvShadow.currentPath = b
                HomeLaunchMpvShadow.position = 6.0
                if (!lag) {
                    h.activity.eventStartFile(3)
                    drain()
                }
            }
            h.call("savePlaybackState", state)
        }
        auditScreen {
            restore(state)
            val loads = events().filter { it.firstOrNull() == "loadfile" }.map { it[1] }
            val index = if (change) 1 else 0
            println(
                "BOUNDARY restoredQueue change=$change waitingForStart=$lag duplicate=$duplicate savedItem=" +
                    state.getString("playback_item") +
                    " loads=" +
                    loads +
                    " picked=" +
                    events().filter { it.first() == "playlist-play-index" }
            )
            assertEquals(
                "recreation must keep both entries in display order",
                listOf(auditPath, b),
                loads,
            )
            assertTrue(
                "recreation must select the playing occurrence",
                listOf("playlist-play-index", index.toString()) in events(),
            )
        }
    }

    @Test
    fun recreatingAfterNativeSwitchKeepsTheNewItemAndQueueBeforeStartCallback() =
        switching(true, false, true)

    @Test
    fun recreatingAfterNativeSwitchKeepsTheSecondOccurrenceOfADuplicate() =
        switching(true, true, true)

    @Test fun recreatingAfterAcknowledgedSwitchKeepsTheNewQueue() = switching(false, false, true)

    @Test fun recreatingWithoutAQueueSwitchKeepsThePlayingItem() = switching(false, false, false)

    private fun loading(initial: Double, loaded: Boolean, bookmark: Long?) {
        val state = Bundle()
        auditScreen {
            seed(bookmark)
            useDao()
            request(2, true)
            queue(auditPath, "/storage/emulated/0/Movies/next.mkv")
            HomeLaunchMpvShadow.currentPath = auditPath
            HomeLaunchMpvShadow.position = initial
            HomeLaunchMpvShadow.duration = 120.0
            h.activity.eventStartFile(2)
            h.activity.eventProperty("duration/full", 120.0)
            if (loaded) h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_FILE_LOADED)
            join("historyQueryJob")
            h.call("savePlaybackState", state)
        }
        auditScreen {
            useDao()
            restore(state)
            assertEquals(auditPath, deliverFile())
            val want = bookmark?.div(1000.0) ?: 0.0
            println(
                "BOUNDARY restoredOpening initial=$initial loaded=$loaded bookmark=$bookmark bundleMs=" +
                    state.getLong("playback_position_ms", -1) +
                    " commands=" +
                    events()
            )
            positionIs(want)
        }
    }

    @Test fun earlyZeroDuringRecreationPreservesAnUnappliedBookmark() = loading(0.0, false, 75000)

    @Test
    fun unreadableNativeTimeDuringRecreationPreservesAnUnappliedBookmark() =
        loading(Double.NaN, false, 75000)

    @Test fun aRecreationAfterHistorySettlesKeepsItsBookmark() = loading(0.0, true, 75000)

    @Test fun restoringFirstTimePlaybackWithNoBookmarkStartsAtZero() = loading(0.0, false, null)

    private fun pending(start: Int?, previous: Long?, warm: Boolean) {
        val state = Bundle()
        val request = Intent(Intent.ACTION_VIEW, Uri.parse(auditUri))
        if (start != null) request.putExtra("position", start)
        auditScreen {
            seed(previous)
            useDao()
            h.set("hasSubmittedPlayback", warm)
            h.set("playerReady", false)
            h.call("onNewIntent", request)
            drain()
            assertTrue(
                "the pending request has not opened its native file yet",
                events().none { it.first() == "loadfile" },
            )
            h.call("savePlaybackState", state)
        }
        auditScreen {
            useDao()
            restore(state, request)
            assertEquals(auditPath, deliverFile())
            println(
                "BOUNDARY pendingLaunch caller=$start wasWarm=$warm saved=$previous commands=" +
                    events()
            )
            positionIs((start?.toLong() ?: previous ?: 0L) / 1000.0)
        }
    }

    @Test
    fun recreationBeforeSurfacePreservesCallersStartWithNoHistory() = pending(75000, null, false)

    @Test
    fun recreationBeforeSurfacePreservesCallersStartOverHistory() = pending(75000, 45000, false)

    @Test fun recreationBeforeSurfacePreservesAnExplicitZero() = pending(0, 45000, false)

    @Test
    fun recreationOfAReplacementWaitingForReadinessPreservesCallersStart() =
        pending(75000, 45000, true)

    @Test fun recreationWithoutCallerStartStillUsesNormalHistory() = pending(null, 45000, false)
}
