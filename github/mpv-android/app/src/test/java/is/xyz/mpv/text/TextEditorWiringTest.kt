package `is`.xyz.mpv.text

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextEditorWiringTest {
    private val source = sequenceOf(
        File("src/main/java/is/xyz/mpv/text/TextEditorActivity.kt"),
        File("app/src/main/java/is/xyz/mpv/text/TextEditorActivity.kt")
    ).first { it.isFile }.readText()

    @Test
    fun `save survives activity recreation and binds conflict version`() {
        assertTrue(source.contains("saveOperation = SaveOperation"))
        assertTrue(source.contains("RetainedState(current, saveOperation)"))
        assertTrue(source.contains("save(actualVersion)"))
        assertTrue(source.contains("TextPresence.ABSENT"))
        assertTrue(source.contains("TextSaveOutcome.CommittedWarning"))
    }

    @Test
    fun `text watcher does not copy full document on every key`() {
        val watcher = source.substringAfter("private class SimpleTextWatcher")
            .substringBefore("companion object")
        assertFalse(watcher.contains("toString()"))
        assertTrue(watcher.contains("changed()"))
    }
}
