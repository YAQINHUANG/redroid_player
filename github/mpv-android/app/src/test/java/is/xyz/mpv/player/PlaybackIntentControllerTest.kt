package `is`.xyz.mpv.player

import `is`.xyz.mpv.player.PlaybackIntentController.Interruption
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackIntentControllerTest {
    @Test
    fun staleDialogCannotResumeNewMediaThatStillHasNoAudioFocus() {
        val intent = PlaybackIntentController()
        val dialog = intent.interrupt(1, false, Interruption.DIALOG)
        val focus = intent.interrupt(1, true, Interruption.AUDIO_FOCUS)
        assertTrue(dialog.command!!.paused)
        assertNull(focus.command)

        // The old dialog does not belong to the new item. The focus loss still does.
        assertNull(intent.release(2, dialog.token))
        assertNull(intent.request(2, observedPaused = true, paused = false))
        assertFalse(intent.allowsGestureResume(2))
        assertFalse(intent.release(2, focus.token)!!.paused)
        assertNull(intent.release(2, focus.token))
    }

    @Test
    fun mediaOrActivityEndDiscardsDialogOwnershipAndPendingResume() {
        val intent = PlaybackIntentController()
        val firstDialog = intent.interrupt(1, false, Interruption.DIALOG)
        intent.endMedia(1)
        assertNull(intent.release(1, firstDialog.token))
        assertFalse(intent.allowsGestureResume(1))

        intent.startMedia(2)
        assertTrue(intent.allowsGestureResume(2))
        val secondDialog = intent.interrupt(2, false, Interruption.DIALOG)
        intent.destroy()
        intent.enterForeground()
        assertNull(intent.release(2, secondDialog.token))
        assertNull(intent.request(2, observedPaused = true, paused = false))
    }
}
