package `is`.xyz.mpv.fileoperation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileCopyResultTest {

    @Test
    fun `parseNative_readsCommittedResultAndEscapedResidualPaths`() {
        val result = FileCopyResult.parseNative(
            """{"code":0,"committed":true,"residualPaths":["根/影片\"A\".bak.1","line\nname"]}"""
        )

        assertEquals(0, result?.code)
        assertTrue(result?.committed == true)
        assertEquals(
            listOf("根/影片\"A\".bak.1", "line\nname"),
            result?.residualPaths
        )
    }

    @Test
    fun `parseNative_rejectsMalformedResidualArray`() {
        assertNull(
            FileCopyResult.parseNative(
                """{"code":7,"committed":false,"residualPaths":["tmp",]}"""
            )
        )
    }
}
