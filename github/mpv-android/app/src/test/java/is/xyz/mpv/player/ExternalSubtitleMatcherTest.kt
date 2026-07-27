package `is`.xyz.mpv.player

import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.*

/** V1.6 ExternalSubtitleMatcher 同目录外挂字幕扫描测试。 */
class ExternalSubtitleMatcherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun entry(name: String, isDir: Boolean = false) =
        SmbEntry(name = name, isDirectory = isDir, size = 0L, mtime = 0L)

    @Test
    fun `nassmb同目录完全匹配优先于包含匹配`() = runTest {
        val smbRepo: SmbRepository = mock {
            onBlocking { listDir(eq(1L), eq("Movies")) } doReturn SmbRepository.ListResult.Success(
                listOf(
                    entry("a.srt"),        // 完全匹配
                    entry("a.zh.srt"),     // 包含匹配
                    entry("a.en.srt"),     // 包含匹配
                    entry("b.srt"),        // 不匹配
                    entry("other.srt")     // 不匹配
                )
            )
        }
        val matcher = ExternalSubtitleMatcher(smbRepo)
        val result = matcher.findCandidates("nassmb://smb/r1/Movies/a.mkv")
        // 完全匹配优先：a.srt 应在 a.zh.srt 之前
        assertEquals(3, result.size)
        assertTrue(result[0].endsWith("/a.srt"))
        // 后两个按 matchPriority 排序（均为包含=1，稳定排序保留输入序）
        assertTrue(result[1].endsWith("/a.zh.srt") || result[1].endsWith("/a.en.srt"))
    }

    @Test
    fun `短文件名不匹配无关字幕前缀`() = runTest {
        val smbRepo: SmbRepository = mock {
            onBlocking { listDir(eq(1L), eq("Movies")) } doReturn SmbRepository.ListResult.Success(
                listOf(
                    entry("a.srt"),
                    entry("a.zh.srt"),
                    entry("abc.srt")
                )
            )
        }
        val matcher = ExternalSubtitleMatcher(smbRepo)
        val result = matcher.findCandidates("nassmb://smb/r1/Movies/a.mkv")
        assertEquals(2, result.size)
        assertFalse(result.any { it.endsWith("/abc.srt") })
    }

    @Test
    fun `nassmb支持ass_ssa_sub_vtt扩展名`() = runTest {
        val smbRepo: SmbRepository = mock {
            onBlocking { listDir(eq(1L), eq("Movies")) } doReturn SmbRepository.ListResult.Success(
                listOf(
                    entry("a.ass"),
                    entry("a.ssa"),
                    entry("a.sub"),
                    entry("a.vtt"),
                    entry("a.txt"),       // 不支持
                    entry("a.mp4")        // 非字幕
                )
            )
        }
        val matcher = ExternalSubtitleMatcher(smbRepo)
        val result = matcher.findCandidates("nassmb://smb/r1/Movies/a.mkv")
        assertEquals(4, result.size)
    }

    @Test
    fun `nassmb扫描失败返回空不抛异常`() = runTest {
        val smbRepo: SmbRepository = mock {
            onBlocking { listDir(eq(1L), eq("Movies")) } doReturn SmbRepository.ListResult.Error(500)
        }
        val matcher = ExternalSubtitleMatcher(smbRepo)
        val result = matcher.findCandidates("nassmb://smb/r1/Movies/a.mkv")
        assertTrue(result.isEmpty())
    }

    @Test
    fun `nassmb无r前缀URI返回空`() = runTest {
        val smbRepo: SmbRepository = mock()
        val matcher = ExternalSubtitleMatcher(smbRepo)
        val result = matcher.findCandidates("nassmb://smb/Movies/a.mkv")
        assertTrue(result.isEmpty())
        verifyNoInteractions(smbRepo)
    }

    @Test
    fun `contentURI返回空不扫描`() = runTest {
        val smbRepo: SmbRepository = mock()
        val matcher = ExternalSubtitleMatcher(smbRepo)
        val result = matcher.findCandidates("content://com.android.externalstorage.documents/abc")
        assertTrue(result.isEmpty())
        verifyNoInteractions(smbRepo)
    }

    @Test
    fun `file协议扫描同目录字幕文件`() = runTest {
        // 用 TemporaryFolder 模拟同目录
        val tmp = tempFolder.newFolder("extsub_test")
        java.io.File(tmp, "video.srt").writeText("1\n00:00:01,000 --> 00:00:02,000\nHi\n")
        java.io.File(tmp, "video.en.srt").writeText("1\n00:00:01,000 --> 00:00:02,000\nHi\n")
        java.io.File(tmp, "other.srt").writeText("")
        val matcher = ExternalSubtitleMatcher(null)
        val uri = "file://" + java.io.File(tmp, "video.mkv").absolutePath
        val result = matcher.findCandidates(uri)
        assertEquals(2, result.size)
        assertTrue(result[0].endsWith("/video.srt")) // 完全匹配优先
    }

    @Test
    fun `file协议文件不存在时返回空`() = runTest {
        val matcher = ExternalSubtitleMatcher(null)
        val result = matcher.findCandidates("file:///nonexistent/path/video.mkv")
        assertTrue(result.isEmpty())
    }

    @Test
    fun `绝对路径扫描同目录字幕文件`() = runTest {
        val tmp = tempFolder.newFolder("absolute_extsub_test")
        java.io.File(tmp, "video.zh.srt").writeText("subtitle")
        val matcher = ExternalSubtitleMatcher(null)

        val result = matcher.findCandidates(java.io.File(tmp, "video.mkv").absolutePath)

        assertEquals(1, result.size)
        assertTrue(result.single().endsWith("/video.zh.srt"))
    }

    @Test
    fun `nassmb目录列表含子目录时跳过`() = runTest {
        val smbRepo: SmbRepository = mock {
            onBlocking { listDir(eq(1L), eq("Movies")) } doReturn SmbRepository.ListResult.Success(
                listOf(
                    entry("a.srt"),
                    entry("subs", isDir = true),  // 子目录应跳过
                    entry("a.zh.srt")
                )
            )
        }
        val matcher = ExternalSubtitleMatcher(smbRepo)
        val result = matcher.findCandidates("nassmb://smb/r1/Movies/a.mkv")
        assertEquals(2, result.size)
    }

    @Test
    fun `smbRepo为null时nassmb返回空`() = runTest {
        val matcher = ExternalSubtitleMatcher(null)
        val result = matcher.findCandidates("nassmb://smb/r1/Movies/a.mkv")
        assertTrue(result.isEmpty())
    }

    // V1.6 去重测试：避免 Activity 重建或多次 START_FILE 时重复 sub-add

    @Test
    fun `dedupe过滤掉已加载的外挂字幕URI`() {
        val candidates = listOf(
            "nassmb://smb/r1/Movies/a.srt",
            "nassmb://smb/r1/Movies/a.zh.srt",
            "nassmb://smb/r1/Movies/a.en.srt"
        )
        val loaded = setOf("nassmb://smb/r1/Movies/a.srt")  // 已加载第一个
        val result = ExternalSubtitleMatcher.dedupe(candidates, loaded)
        assertEquals(2, result.size)
        assertFalse(result.contains("nassmb://smb/r1/Movies/a.srt"))
        assertTrue(result.contains("nassmb://smb/r1/Movies/a.zh.srt"))
        assertTrue(result.contains("nassmb://smb/r1/Movies/a.en.srt"))
    }

    @Test
    fun `dedupe空已加载集合返回全部候选`() {
        val candidates = listOf("file:///tmp/a.srt", "file:///tmp/a.zh.srt")
        val result = ExternalSubtitleMatcher.dedupe(candidates, emptySet())
        assertEquals(2, result.size)
    }

    @Test
    fun `dedupe全部已加载返回空`() {
        val candidates = listOf("file:///tmp/a.srt")
        val loaded = setOf("file:///tmp/a.srt")
        val result = ExternalSubtitleMatcher.dedupe(candidates, loaded)
        assertTrue(result.isEmpty())
    }

    @Test
    fun `dedupe保留候选顺序`() {
        val candidates = listOf(
            "nassmb://smb/r1/Movies/a.srt",   // 完全匹配优先
            "nassmb://smb/r1/Movies/a.zh.srt" // 包含匹配
        )
        val loaded = setOf("nassmb://smb/r1/Movies/a.zh.srt")
        val result = ExternalSubtitleMatcher.dedupe(candidates, loaded)
        assertEquals(1, result.size)
        assertEquals("nassmb://smb/r1/Movies/a.srt", result[0])
    }

    @Test
    fun `subAdd命令把语言后缀传给mpv轨道`() {
        val command = ExternalSubtitleMatcher.buildSubAddCommand(
            "nassmb://smb/r1/Movies/a.mkv",
            "nassmb://smb/r1/Movies/a.en.srt"
        )

        assertArrayEquals(
            arrayOf("sub-add", "nassmb://smb/r1/Movies/a.en.srt", "auto", "", "eng"),
            command
        )
    }

    @Test
    fun `forced等修饰词不覆盖真实语言后缀`() {
        val command = ExternalSubtitleMatcher.buildSubAddCommand(
            "nassmb://smb/r1/Movies/a.mkv",
            "nassmb://smb/r1/Movies/a.en.forced.srt"
        )

        assertEquals("eng", command.last())
    }

    @Test
    fun `无语言后缀的subAdd命令不伪造语言`() {
        val command = ExternalSubtitleMatcher.buildSubAddCommand(
            "file:///Movies/a.mkv",
            "file:///Movies/a.srt"
        )

        assertArrayEquals(arrayOf("sub-add", "file:///Movies/a.srt", "auto"), command)
    }
}
