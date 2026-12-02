package `is`.xyz.mpv.timeline

import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.time.Duration
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [CandidateNativeShadow::class, HomeLaunchActivityShadow::class],
)
class CandidateSeekConfirmationTest {
    @org.junit.After fun restoreNative() = CandidateNativeShadow.restore()

    @Before fun reset() = CandidateNativeShadow.reset()

    private fun unreliable(kind: String, at: Double) = auditScreen {
        seed(45000)
        val gate = CandidateReadGate(dao())
        useDao(gate)
        try {
            begin(position = 0.0)
            gate.awaitRead()
            media.onPlay()
            drain()
            progress(at, true)
            if (kind == "unreadable") HomeLaunchMpvShadow.position = Double.NaN
            if (kind == "seeking") CandidateNativeShadow.isSeeking = true
            gate.released.complete(Unit)
            join("historyQueryJob")
            val early = events().count { it.take(2) == listOf("seek", "45.0") }
            CandidateNativeShadow.isSeeking = false
            if (early == 0) HomeLaunchMpvShadow.position = at
            h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            drain()
            println(
                "BOUNDARY lateRead observation=$kind at=$at early=$early final=" +
                    HomeLaunchMpvShadow.position
            )
            positionIs(maxOf(at, 45.0))
        } finally {
            gate.released.complete(Unit)
            CandidateNativeShadow.isSeeking = false
        }
    }

    @Test
    fun historyDuringMissingNativeTimeDoesNotRewindEstablishedProgress() =
        unreliable("unreadable", 70.0)

    @Test fun historyDuringASeekDoesNotRewindEstablishedProgress() = unreliable("seeking", 70.0)

    @Test
    fun historyWithStableNativeTimeDoesNotRewindEstablishedProgress() = unreliable("stable", 70.0)

    @Test fun anEarlierPositionCanStillResumeAfterTheRead() = unreliable("stable", 12.0)

    @Test fun recoveryOfTimeBelowTheBookmarkCanStillResume() = unreliable("unreadable", 12.0)

    private fun overlap(interpose: Boolean, afterRestart: Boolean, rejected: Boolean = false) =
        auditScreen {
            seed(75000)
            val gate = CandidateReadGate(dao())
            useDao(gate)
            try {
                begin(position = 40.0)
                gate.awaitRead()
                HomeLaunchMpvShadow.trackSeekPosition = false
                media.onSeekTo(25000)
                drain()
                sendUserReply(if (rejected) -12 else 0)
                if (!rejected) h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_SEEK)
                fun idleKey() {
                    forwardKey(
                        KeyEvent.KEYCODE_DPAD_RIGHT,
                        "ctrl+alt+RIGHT",
                        KeyEvent.META_CTRL_ON or KeyEvent.META_ALT_ON,
                    )
                }
                if (interpose && !afterRestart) idleKey()
                if (!rejected) {
                    HomeLaunchMpvShadow.position = 25.0
                    h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
                    drain()
                }
                if (interpose && afterRestart) idleKey()
                HomeLaunchMpvShadow.trackSeekPosition = true
                gate.released.complete(Unit)
                join("historyQueryJob")
                main.idleFor(Duration.ofMillis(5300))
                drain()
                pauseSave()
                println(
                    "BOUNDARY keyDuringMediaSeek interpose=$interpose after=$afterRestart reject=$rejected final=" +
                        HomeLaunchMpvShadow.position +
                        " history=" +
                        saved()
                )
                val expected = if (rejected) 75.0 else 25.0
                positionIs(expected)
                assertEquals((expected * 1000).toLong(), saved()?.first)
            } finally {
                gate.released.complete(Unit)
            }
        }

    @Test fun unboundKeyBetweenAcceptedSeekAndRestartCannotReplaceThatSeek() = overlap(true, false)

    @Test fun unboundKeyAfterAcknowledgedLandingPreservesThatSeek() = overlap(true, true)

    @Test fun acceptedMediaSeekWithoutAnInterveningKeyPersists() = overlap(false, false)

    @Test fun unboundKeyAfterARejectedMediaSeekStillAllowsTheBookmark() = overlap(true, false, true)

    private fun rejectInitial(fail: Boolean) = auditScreen {
        seed(45000)
        useDao()
        val surface = ReflectionHelpers.getField<Any>(h.binding.player, "surfaceLifecycle")
        ReflectionHelpers.setField(surface, "attached", true)
        h.call(
            "onNewIntent",
            Intent(Intent.ACTION_VIEW, Uri.parse("file:///storage/emulated/0/Movies/temporary.m3u"))
                .putExtra("position", 75000),
        )
        drain()
        val parent = HomeLaunchMpvShadow.loadReceipts.last()
        HomeLaunchMpvShadow.currentPath = "/storage/emulated/0/Movies/temporary.m3u"
        HomeLaunchMpvShadow.currentEntryId = parent
        h.activity.eventStartFile(parent)
        h.activity.eventEndFile(parent, MpvEvent.MPV_END_FILE_REASON_REDIRECT, 900, 1)
        HomeLaunchMpvShadow.currentEntryId = 900
        HomeLaunchMpvShadow.currentPath = auditPath
        HomeLaunchMpvShadow.position = 0.0
        h.activity.eventStartFile(900)
        CandidateNativeShadow.rejectNextSynchronousSeek = fail
        h.activity.eventPlaybackEntry(900, MpvEvent.MPV_EVENT_FILE_LOADED)
        join("historyQueryJob")
        h.activity.eventProperty("duration/full", 120.0)
        h.activity.eventPlaybackEntry(900, MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
        drain()
        println(
            "BOUNDARY redirected synchronous rejection=$fail retried=" +
                events() +
                " final=" +
                HomeLaunchMpvShadow.position
        )
        positionIs(75.0)
    }

    @Test fun transientRefusalOfRedirectedStartCanRecoverAtTheFirstRestart() = rejectInitial(true)

    @Test fun successfulRedirectedStartIsAppliedNormally() = rejectInitial(false)
}
