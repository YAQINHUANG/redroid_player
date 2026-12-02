package `is`.xyz.mpv.timeline

import android.os.Bundle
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
class Stage1SavedStateAuditTest {
    private fun recreate(action: String, leave: Boolean, expected: Double) {
        val state = Bundle()
        auditScreen {
            seed(45000)
            useDao()
            begin()
            join("historyQueryJob")
            positionIs(45.0)
            HomeLaunchMpvShadow.queue.clear()
            HomeLaunchMpvShadow.queue.addAll(
                listOf("/storage/emulated/0/Movies/before.mkv", auditPath)
            )
            HomeLaunchMpvShadow.playingIndex = 1
            progress(45.0)
            pauseSave()
            when (action) {
                "preview",
                "cancel" -> {
                    assertTrue(c.beginScrubForTest())
                    c.moveScrubForTest(85.0)
                    drain()
                    positionIs(85.0)
                    if (action == "cancel") {
                        strip.onScrubCancel()
                        drain()
                        if (HomeLaunchMpvShadow.exactSeeks.isEmpty()) {
                            c.onMpvPlaybackRestart()
                            drain()
                        }
                        HomeLaunchMpvShadow.position = 45.0
                        c.onMpvCommandReply(HomeLaunchMpvShadow.exactSeeks.last().second, 0)
                        c.onMpvSeekStarted()
                        c.onMpvPlaybackRestart()
                        drain()
                    }
                }
                "confirmed" -> {
                    media.onSeekTo(75000)
                    drain()
                    sendUserReply()
                    fireSeekRestart()
                    positionIs(75.0)
                }
                "natural" -> progress(65.0)
            }
            if (leave) {
                h.call("leavePlaybackPresentation", false)
                drain()
            }
            h.call("savePlaybackState", state)
            assertEquals(auditPath, state.getString("playback_item"))
            assertEquals(1, state.getInt("playback_index", -1))
        }
        auditScreen {
            val pending = checkNotNull(h.call("readSavedPlayback", state))
            assertEquals(
                true,
                h.call(
                    "selectPlaybackRequest",
                    ReflectionHelpers.getField<Any>(pending, "owner"),
                    state,
                ),
            )
            h.set("pendingPlayback", pending)
            val surface = ReflectionHelpers.getField<Any>(h.binding.player, "surfaceLifecycle")
            ReflectionHelpers.setField(surface, "attached", true)
            h.call("consumePendingPlayback")
            drain()
            val restored =
                events().last { it.firstOrNull() == "loadfile" && it.getOrNull(1) == auditPath }
            assertTrue(listOf("playlist-play-index", "1") in events())
            println(
                "AUDIT recreation action=$action leave=$leave saved=" +
                    state.getLong("playback_position_ms") +
                    " load=" +
                    restored
            )
            assertEquals(
                "fresh Activity must restore the stable playback position",
                expected,
                restored.last().removePrefix("start=").toDouble(),
                0.001,
            )
        }
    }

    @Test
    fun abandonedPreviewCannotBecomeTheStartOfARecreatedActivity() = recreate("preview", true, 45.0)

    @Test
    fun inFlightPreviewCannotBecomeTheStartOfARecreatedActivity() = recreate("preview", false, 45.0)

    @Test fun cancelledAndSettledPreviewRestoresTheAnchor() = recreate("cancel", true, 45.0)

    @Test fun explicitConfirmedSeekSurvivesActivityRecreation() = recreate("confirmed", true, 75.0)

    @Test fun naturalPlaybackSurvivesActivityRecreation() = recreate("natural", true, 65.0)
}
