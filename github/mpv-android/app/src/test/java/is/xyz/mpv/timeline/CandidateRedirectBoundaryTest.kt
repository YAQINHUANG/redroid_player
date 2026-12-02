package `is`.xyz.mpv.timeline

import android.content.Intent
import android.net.Uri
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
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class],
)
class CandidateRedirectBoundaryTest {
    private fun redirect(
        action: String,
        initial: Int = 75000,
        nested: Boolean = false,
        late: Boolean = false,
    ) = auditScreen {
        seed(45000)
        useDao()
        val surface = ReflectionHelpers.getField<Any>(h.binding.player, "surfaceLifecycle")
        ReflectionHelpers.setField(surface, "attached", true)
        h.call(
            "onNewIntent",
            Intent(Intent.ACTION_VIEW, Uri.parse("file:///storage/emulated/0/Movies/items.m3u"))
                .putExtra("position", initial),
        )
        h.executor.runAll()
        drain()
        val parent = HomeLaunchMpvShadow.loadReceipts.last()
        fun start(id: Long, path: String, position: Double = 0.0) {
            HomeLaunchMpvShadow.currentEntryId = id
            HomeLaunchMpvShadow.currentPath = path
            HomeLaunchMpvShadow.position = position
            HomeLaunchMpvShadow.duration = 120.0
            h.activity.eventStartFile(id)
        }
        start(parent, "/storage/emulated/0/Movies/items.m3u")
        h.activity.eventEndFile(parent, MpvEvent.MPV_END_FILE_REASON_REDIRECT, 800L, 2)
        val child = if (nested) 900L else 800L
        if (nested) {
            start(800L, "/storage/emulated/0/Movies/inner.m3u")
            h.activity.eventEndFile(800L, MpvEvent.MPV_END_FILE_REASON_REDIRECT, 900L, 2)
        }
        start(child, auditPath)
        h.activity.eventProperty("duration/full", 120.0)
        join("historyQueryJob")
        fun intervene() {
            when (action) {
                "rejectedBefore",
                "rejectedAfter",
                "accepted" -> {
                    HomeLaunchMpvShadow.trackSeekPosition = false
                    media.onSeekTo(25000)
                    drain()
                    HomeLaunchMpvShadow.trackSeekPosition = true
                    if (action == "rejectedBefore") sendUserReply(-12)
                }
                "idleKey" ->
                    forwardKey(
                        KeyEvent.KEYCODE_DPAD_RIGHT,
                        "ctrl+alt+RIGHT",
                        KeyEvent.META_CTRL_ON or KeyEvent.META_ALT_ON,
                    )
                "slowKey" -> forwardKey(KeyEvent.KEYCODE_DPAD_RIGHT, "RIGHT")
            }
        }
        if (!late) intervene()
        h.activity.eventPlaybackEntry(child, MpvEvent.MPV_EVENT_FILE_LOADED)
        drain()
        if (late) intervene()
        when (action) {
            "rejectedAfter" -> sendUserReply(-12)
            "accepted" -> {
                sendUserReply()
                HomeLaunchMpvShadow.position = 25.0
                fireSeekRestart(child)
            }
            "slowKey" -> {
                HomeLaunchMpvShadow.position = 5.0
                fireSeekRestart(child)
            }
            "idleKey" -> main.idleFor(Duration.ofMillis(5100))
        }
        h.activity.eventPlaybackEntry(child, MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
        drain()
        val target =
            when (action) {
                "accepted" -> 25.0
                "slowKey" -> 5.0
                else -> initial / 1000.0
            }
        println(
            "BOUNDARY redirect action=$action afterLoaded=$late nested=$nested caller=$initial expected=$target pos=" +
                HomeLaunchMpvShadow.position +
                " commands=" +
                events()
        )
        positionIs(target)
    }

    @Test fun rejectedEarlyInputMustReleaseTheOriginalPlaylistStart() = redirect("rejectedAfter")

    @Test fun keyProducingNoSeekMustReleaseTheOriginalPlaylistStart() = redirect("idleKey")

    @Test
    fun nestedRedirectRetainsCallerStartAfterInputRejection() =
        redirect("rejectedAfter", nested = true)

    @Test fun rejectionBeforeFileLoadedLeavesTheOriginalStartIntact() = redirect("rejectedBefore")

    @Test
    fun rejectedInputAfterFileLoadedKeepsTheAppliedStart() = redirect("rejectedAfter", late = true)

    @Test fun completedEarlyUserSeekWinsOverTheCaller() = redirect("accepted")

    @Test fun completedEarlyNavigationKeyWinsOverTheCaller() = redirect("slowKey")

    @Test fun nestedRedirectWithoutOtherInputAppliesCallerStart() = redirect("none", nested = true)

    @Test fun nestedRedirectCanApplyExplicitZero() = redirect("none", 0, true)
}
