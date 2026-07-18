package `is`.xyz.mpv.browser

internal enum class BrowserBackAction {
    EXIT_SELECTION,
    UP_DIRECTORY,
    ROOT_LIST,
    FINISH
}

internal object BrowserBackNavigation {
    fun resolve(
        selectionActive: Boolean,
        browsingRoot: Boolean,
        pathSegmentCount: Int
    ): BrowserBackAction = when {
        selectionActive -> BrowserBackAction.EXIT_SELECTION
        browsingRoot && pathSegmentCount > 1 -> BrowserBackAction.UP_DIRECTORY
        browsingRoot -> BrowserBackAction.ROOT_LIST
        else -> BrowserBackAction.FINISH
    }
}
