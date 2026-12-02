package `is`.xyz.mpv.timeline

import android.view.KeyEvent
import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class],
)
class CandidateNativeInputTest {
    private fun nativeKey(code: Int, name: String, landing: Double, openRead: Boolean) =
        auditScreen {
            seed(75000)
            val gate = CandidateReadGate(dao())
            useDao(gate)
            try {
                begin(position = 40.0)
                gate.awaitRead()
                if (!openRead) {
                    gate.released.complete(Unit)
                    join("historyQueryJob")
                    positionIs(75.0)
                }
                forwardKey(code, name)
                signalPosition(landing)
                gate.released.complete(Unit)
                join("historyQueryJob")
                pauseSave()
                println(
                    "BOUNDARY key=$name outstandingLookup=$openRead landed=$landing final=" +
                        HomeLaunchMpvShadow.position +
                        " stored=" +
                        saved()
                )
                positionIs(landing)
                assertEquals((landing * 1000).toLong(), saved()?.first)
            } finally {
                gate.released.complete(Unit)
            }
        }

    @Test
    fun pageDownChapterSeekSurvivesPendingHistory() =
        nativeKey(KeyEvent.KEYCODE_PAGE_DOWN, "PGDWN", 30.0, true)

    @Test
    fun homeSeekToBeginningSurvivesPendingHistory() =
        nativeKey(KeyEvent.KEYCODE_MOVE_HOME, "HOME", 0.0, true)

    @Test
    fun mediaRewindSurvivesPendingHistory() =
        nativeKey(KeyEvent.KEYCODE_MEDIA_REWIND, "REWIND", 0.0, true)

    @Test
    fun pageDownChapterSeekPersistsBehindEarlierBookmark() =
        nativeKey(KeyEvent.KEYCODE_PAGE_DOWN, "PGDWN", 30.0, false)

    @Test
    fun mediaRewindPersistsBehindEarlierBookmark() =
        nativeKey(KeyEvent.KEYCODE_MEDIA_REWIND, "REWIND", 15.0, false)

    @Test
    fun homeSeekToBeginningPersistsBehindEarlierBookmark() =
        nativeKey(KeyEvent.KEYCODE_MOVE_HOME, "HOME", 0.0, false)

    @Test
    fun forwardChapterAlreadyAheadOfBookmarkRemainsThere() =
        nativeKey(KeyEvent.KEYCODE_PAGE_UP, "PGUP", 90.0, true)

    @Test
    fun forwardMediaSeekAlreadyAheadOfBookmarkRemainsThere() =
        nativeKey(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, "FORWARD", 100.0, true)

    @Test
    fun leftArrowSeekSurvivesPendingHistory() =
        nativeKey(KeyEvent.KEYCODE_DPAD_LEFT, "LEFT", 35.0, true)

    private fun slowKey(waitMs: Long, started: Boolean, finished: Boolean = false) = auditScreen {
        seed(75000)
        val gate = CandidateReadGate(dao())
        useDao(gate)
        try {
            begin(position = 40.0)
            gate.awaitRead()
            forwardKey(KeyEvent.KEYCODE_DPAD_LEFT, "LEFT")
            if (started) h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_SEEK)
            if (finished) {
                HomeLaunchMpvShadow.position = 35.0
                h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            }
            gate.released.complete(Unit)
            join("historyQueryJob")
            main.idleFor(Duration.ofMillis(waitMs))
            drain()
            val unwanted = events().count { it.take(2) == listOf("seek", "75.0") }
            println(
                "BOUNDARY keyboard wait=$waitMs started=$started finished=$finished bookmarkCommands=$unwanted stored=" +
                    saved()
            )
            assertEquals(
                "a seek already under way must keep its place until its restart",
                if (!started && waitMs >= 5000) 1 else 0,
                unwanted,
            )
        } finally {
            gate.released.complete(Unit)
        }
    }

    @Test
    fun confirmedKeyboardSeekStillLoadingAtFiveSecondsRetainsUserIntent() = slowKey(5100, true)

    @Test
    fun confirmedKeyboardSeekStillLoadingAtTenSecondsRetainsUserIntent() = slowKey(10100, true)

    @Test fun pendingKeyboardSeekRemainsProtectedBeforeTheDeadline() = slowKey(4500, true)

    @Test fun unmappedKeyThatNeverSeeksReleasesHistoryAfterTheDeadline() = slowKey(5100, false)

    @Test fun completedKeyboardSeekRemainsProtectedAfterTheDeadline() = slowKey(5100, true, true)
}
