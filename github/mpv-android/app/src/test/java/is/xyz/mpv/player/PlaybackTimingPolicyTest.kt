package `is`.xyz.mpv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackTimingPolicyTest {
    @Test
    fun videoOnlyFastPlaybackUsesDisplayDropSync() {
        assertEquals(
            "display-vdrop",
            PlaybackTimingPolicy.videoSyncFor(speed = 4.0, hasAudio = false, configured = "audio")
        )
    }

    @Test
    fun audioPlaybackKeepsConfiguredSyncAtFastSpeed() {
        assertEquals(
            "audio",
            PlaybackTimingPolicy.videoSyncFor(speed = 4.0, hasAudio = true, configured = "audio")
        )
    }

    @Test
    fun normalSpeedRestoresConfiguredSyncWithoutAudio() {
        assertEquals(
            "audio",
            PlaybackTimingPolicy.videoSyncFor(speed = 1.0, hasAudio = false, configured = "audio")
        )
    }

    @Test
    fun mediumSpeedKeepsConfiguredSyncWithoutAudio() {
        assertEquals(
            "audio",
            PlaybackTimingPolicy.videoSyncFor(speed = 1.5, hasAudio = false, configured = "audio")
        )
    }

    @Test
    fun fastPlaybackEnablesDecoderAndVoFrameDrop() {
        assertEquals("decoder+vo", PlaybackTimingPolicy.frameDropFor(speed = 4.0))
    }

    @Test
    fun normalPlaybackRestoresVoFrameDrop() {
        assertEquals("vo", PlaybackTimingPolicy.frameDropFor(speed = 1.0))
    }

    @Test
    fun videoOnlyFastPlaybackSkipsNonReferenceFrames() {
        assertEquals(
            "nonkey",
            PlaybackTimingPolicy.decoderSkipFrameFor(speed = 4.0, hasAudio = false)
        )
        assertEquals(
            "nonref",
            PlaybackTimingPolicy.decoderSkipFrameFor(speed = 2.0, hasAudio = false)
        )
    }

    @Test
    fun normalOrAudioPlaybackRestoresDecoderFrameDefault() {
        assertEquals(
            "default",
            PlaybackTimingPolicy.decoderSkipFrameFor(speed = 1.0, hasAudio = false)
        )
        assertEquals(
            "default",
            PlaybackTimingPolicy.decoderSkipFrameFor(speed = 4.0, hasAudio = true)
        )
    }

    @Test
    fun missingSelectedAudioPropertyUsesAidToDetectVideoOnlyPlayback() {
        assertEquals(false, PlaybackTimingPolicy.hasSelectedAudio(selected = null, aid = -1))
    }

    @Test
    fun unavailableAudioPropertiesKeepSafeAudioDefault() {
        assertEquals(true, PlaybackTimingPolicy.hasSelectedAudio(selected = null, aid = null))
    }

    @Test
    fun trackListDetectsVideoOnlyPlaybackWhenSelectedAudioIsUnavailable() {
        assertEquals(
            false,
            PlaybackTimingPolicy.hasSelectedAudio(selected = null, aid = null, hasAudioTrack = false)
        )
    }

    @Test
    fun trackListDetectsAudioPlaybackWhenSelectedAudioIsUnavailable() {
        assertEquals(
            true,
            PlaybackTimingPolicy.hasSelectedAudio(selected = null, aid = null, hasAudioTrack = true)
        )
    }
}
