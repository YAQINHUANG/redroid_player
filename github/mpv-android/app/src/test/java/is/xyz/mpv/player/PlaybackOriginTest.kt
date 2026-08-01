package `is`.xyz.mpv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackOriginTest {
    @Test
    fun `SMB URI解析rootId媒体路径和父目录`() {
        val result = PlaybackOrigin.parse("nassmb://smb/r7/Movies/Season 1/a.mkv")

        assertTrue(result is PlaybackOrigin.ParseResult.Valid)
        val origin = (result as PlaybackOrigin.ParseResult.Valid).origin
        assertEquals(7L, origin.rootId)
        assertEquals("Movies/Season 1/a.mkv", origin.mediaPath)
        assertEquals("Movies/Season 1", origin.parentPath)
        assertEquals("a.mkv", origin.displayName)
        assertEquals(PlaybackOrigin.DeleteMode.SMB, origin.deleteMode)
    }

    @Test
    fun `SMB根目录文件父目录为空`() {
        val result = PlaybackOrigin.parse("nassmb://smb/r7/a.mkv")

        assertTrue(result is PlaybackOrigin.ParseResult.Valid)
        assertEquals("", (result as PlaybackOrigin.ParseResult.Valid).origin.parentPath)
    }

    @Test
    fun `SMB文件名加号必须保留不可解码为空格`() {
        val result = PlaybackOrigin.parse("nassmb://smb/r7/Movies/A+B.mkv")

        assertTrue(result is PlaybackOrigin.ParseResult.Valid)
        assertEquals("Movies/A+B.mkv", (result as PlaybackOrigin.ParseResult.Valid).origin.mediaPath)
        assertEquals("A+B.mkv", result.origin.displayName)
    }

    @Test
    fun `SMB空路径非法rootId路径穿越和反斜杠均拒绝`() {
        listOf(
            "nassmb://smb/r7/",
            "nassmb://smb/r0/a.mkv",
            "nassmb://smb/rx/a.mkv",
            "nassmb://smb/r7/Movies/../a.mkv",
            "nassmb://smb/r7/Movies\\a.mkv",
        ).forEach { uri ->
            assertTrue("应拒绝 $uri", PlaybackOrigin.parse(uri) is PlaybackOrigin.ParseResult.Invalid)
        }
    }

    @Test
    fun `确认前无删除能力副作用`() {
        val origin = (PlaybackOrigin.parse("nassmb://smb/r7/a.mkv") as PlaybackOrigin.ParseResult.Valid).origin

        assertEquals(PlaybackOrigin.DeleteMode.SMB, origin.deleteMode)
        assertTrue(origin.canDelete)
    }

    @Test
    fun `file可写时允许永久删除不可写时拒绝`() {
        val writable = PlaybackOrigin.parse(
            "file:///sdcard/a.mkv",
            PlaybackOrigin.DeleteAccess(fileExists = true, fileWritable = true),
        ) as PlaybackOrigin.ParseResult.Valid
        val readOnly = PlaybackOrigin.parse(
            "file:///sdcard/a.mkv",
            PlaybackOrigin.DeleteAccess(fileExists = true, fileWritable = false),
        ) as PlaybackOrigin.ParseResult.Valid

        assertEquals(PlaybackOrigin.DeleteMode.PERMANENT, writable.origin.deleteMode)
        assertEquals(PlaybackOrigin.DeleteMode.NONE, readOnly.origin.deleteMode)
    }

    @Test
    fun `file目录不得删除`() {
        val result = PlaybackOrigin.parse(
            "file:///sdcard/Movies",
            PlaybackOrigin.DeleteAccess(fileExists = true, fileWritable = true, fileIsDirectory = true),
        )

        assertTrue(result is PlaybackOrigin.ParseResult.Invalid)
    }

    @Test
    fun `content需要删除授权和父目录上下文`() {
        val allowed = PlaybackOrigin.parse(
            "content://media/external/video/media/7",
            PlaybackOrigin.DeleteAccess(
                contentCanDelete = true,
                contentParentUri = "content://media/external/video/media",
            ),
        ) as PlaybackOrigin.ParseResult.Valid
        val denied = PlaybackOrigin.parse(
            "content://media/external/video/media/7",
            PlaybackOrigin.DeleteAccess(contentCanDelete = false, contentParentUri = "content://media/external/video/media"),
        ) as PlaybackOrigin.ParseResult.Valid

        assertEquals(PlaybackOrigin.DeleteMode.PERMANENT, allowed.origin.deleteMode)
        assertEquals(PlaybackOrigin.DeleteMode.NONE, denied.origin.deleteMode)
        assertEquals(
            "content://media/external/video/media",
            allowed.origin.parentUri,
        )
    }
}
