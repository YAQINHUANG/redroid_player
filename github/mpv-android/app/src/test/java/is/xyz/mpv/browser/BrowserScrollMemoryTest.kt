package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrowserScrollMemoryTest {

    @Test
    fun `同一根和目录路径保存并读取锚点`() {
        val memory = BrowserScrollMemory()
        val key = BrowserLocationKey.of(7L, "/Movies//2026/")
        val anchor = BrowserScrollAnchor("episode-042", false, 42, -8)

        memory.save(key, anchor)

        assertEquals(anchor, memory.get(BrowserLocationKey.of(7L, "Movies/2026")))
    }

    @Test
    fun `每个目录层级使用独立位置`() {
        val memory = BrowserScrollMemory()
        val root = BrowserLocationKey.of(7L, "Movies")
        val child = BrowserLocationKey.of(7L, "Movies/Season 1")

        memory.save(root, BrowserScrollAnchor("Season 1", true, 10, -4))
        memory.save(child, BrowserScrollAnchor("episode-009", false, 9, -3))

        assertEquals("Season 1", memory.get(root)?.entryName)
        assertEquals("episode-009", memory.get(child)?.entryName)
    }

    @Test
    fun `稳定条目身份优先于旧位置并在条目消失时限制位置`() {
        val memory = BrowserScrollMemory()
        val anchor = BrowserScrollAnchor("target", false, 99, 12)
        val entries = listOf(
            SmbEntry("first.txt", false, 0L, 0L),
            SmbEntry("target", false, 0L, 0L),
            SmbEntry("last.txt", false, 0L, 0L),
        )

        assertEquals(1, memory.resolvePosition(anchor, entries))
        assertEquals(2, memory.resolvePosition(anchor.copy(entryName = "gone"), entries))
        assertEquals(0, memory.resolvePosition(anchor, emptyList()))
    }

    @Test
    fun `超出容量时淘汰最久未访问目录`() {
        val memory = BrowserScrollMemory(capacity = 128)
        repeat(128) { index ->
            memory.save(
                BrowserLocationKey.of(7L, "dir-$index"),
                BrowserScrollAnchor("item-$index", false, index, 0)
            )
        }
        memory.get(BrowserLocationKey.of(7L, "dir-1"))
        memory.save(
            BrowserLocationKey.of(7L, "dir-128"),
            BrowserScrollAnchor("item-128", false, 128, 0)
        )

        assertNull(memory.get(BrowserLocationKey.of(7L, "dir-0")))
        assertEquals("item-1", memory.get(BrowserLocationKey.of(7L, "dir-1"))?.entryName)
    }
}
