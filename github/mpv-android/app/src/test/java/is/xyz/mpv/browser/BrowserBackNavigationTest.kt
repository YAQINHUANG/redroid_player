package `is`.xyz.mpv.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserBackNavigationTest {

    @Test
    fun selectionMode_exitsSelectionBeforeChangingDirectory() {
        assertEquals(
            BrowserBackAction.EXIT_SELECTION,
            BrowserBackNavigation.resolve(selectionActive = true, browsingRoot = true, pathSegmentCount = 3)
        )
    }

    @Test
    fun nestedNasDirectory_returnsToParentDirectory() {
        assertEquals(
            BrowserBackAction.UP_DIRECTORY,
            BrowserBackNavigation.resolve(selectionActive = false, browsingRoot = true, pathSegmentCount = 3)
        )
    }

    @Test
    fun nasRoot_returnsToRootListBeforeFinishing() {
        assertEquals(
            BrowserBackAction.ROOT_LIST,
            BrowserBackNavigation.resolve(selectionActive = false, browsingRoot = true, pathSegmentCount = 1)
        )
    }

    @Test
    fun rootList_allowsActivityToFinish() {
        assertEquals(
            BrowserBackAction.FINISH,
            BrowserBackNavigation.resolve(selectionActive = false, browsingRoot = false, pathSegmentCount = 1)
        )
    }
}
