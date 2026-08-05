package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrowserPlaybackPlannerTest {

    @Test
    fun `按当前文件夹排序生成全部视频并保留点击项索引`() {
        val directory = SmbEntry("episode", true, 0, 0)
        val entries = listOf(
            SmbEntry("clip10.MKV", false, 10, 3),
            SmbEntry("clip2.mxf", false, 20, 2),
            SmbEntry("notes.txt", false, 1, 1),
            directory,
            SmbEntry("clip1.RMVB", false, 30, 1),
        )

        val plan = BrowserPlaybackPlanner.plan(
            entries = entries,
            clicked = entries[0],
            sortField = SortField.NAME,
            sortDir = SortDir.ASC,
            naturalSort = true,
            showHidden = false,
        )

        requireNotNull(plan)
        assertEquals(listOf("clip1.RMVB", "clip2.mxf", "clip10.MKV"), plan.entries.map { it.name })
        assertEquals(2, plan.startIndex)
    }

    @Test
    fun `播放列表遵循修改时间倒序且排除隐藏文件`() {
        val clicked = SmbEntry("b.webm", false, 1, 2)
        val entries = listOf(
            SmbEntry(".hidden.mp4", false, 1, 99),
            clicked,
            SmbEntry("a.ts", false, 1, 5),
            SmbEntry("cover.jpg", false, 1, 100),
        )

        val plan = BrowserPlaybackPlanner.plan(
            entries = entries,
            clicked = clicked,
            sortField = SortField.MODIFIED,
            sortDir = SortDir.DESC,
            naturalSort = false,
            showHidden = false,
        )

        requireNotNull(plan)
        assertEquals(listOf("a.ts", "b.webm"), plan.entries.map { it.name })
        assertEquals(1, plan.startIndex)
    }

    @Test
    fun `播放列表遵循文件大小排序`() {
        val clicked = SmbEntry("large.mp4", false, 20, 1)
        val entries = listOf(
            clicked,
            SmbEntry("small.mkv", false, 10, 1),
            SmbEntry("middle.ts", false, 15, 1),
        )

        val plan = BrowserPlaybackPlanner.plan(
            entries = entries,
            clicked = clicked,
            sortField = SortField.SIZE,
            sortDir = SortDir.DESC,
            naturalSort = false,
            showHidden = false,
        )

        requireNotNull(plan)
        assertEquals(listOf("large.mp4", "middle.ts", "small.mkv"), plan.entries.map { it.name })
        assertEquals(0, plan.startIndex)
    }

    @Test
    fun `点击非视频或已被隐藏的文件不生成播放计划`() {
        val text = SmbEntry("readme.txt", false, 1, 1)
        val hidden = SmbEntry(".clip.mp4", false, 1, 1)
        val entries = listOf(text, hidden)

        assertNull(
            BrowserPlaybackPlanner.plan(
                entries,
                text,
                SortField.NAME,
                SortDir.ASC,
                naturalSort = false,
                showHidden = false,
            ),
        )
        assertNull(
            BrowserPlaybackPlanner.plan(
                entries,
                hidden,
                SortField.NAME,
                SortDir.ASC,
                naturalSort = false,
                showHidden = false,
            ),
        )
    }

    @Test
    fun `点击项在目录快照中消失时降级为单项播放`() {
        val clicked = SmbEntry("gone.mp4", false, 1, 1)

        val plan = BrowserPlaybackPlanner.plan(
            entries = emptyList(),
            clicked = clicked,
            sortField = SortField.NAME,
            sortDir = SortDir.ASC,
            naturalSort = false,
            showHidden = false,
        )

        requireNotNull(plan)
        assertEquals(listOf("gone.mp4"), plan.entries.map { it.name })
        assertEquals(0, plan.startIndex)
    }
}
