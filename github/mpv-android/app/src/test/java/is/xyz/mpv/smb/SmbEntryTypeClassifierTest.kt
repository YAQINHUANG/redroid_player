package `is`.xyz.mpv.smb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbEntryTypeClassifierTest {

    @Test
    fun `常见视频扩展名大小写不敏感且统一归类`() {
        assertEquals(SmbEntryType.VIDEO, SmbEntryTypeClassifier.classify("clip.MXF", false))
        assertEquals(SmbEntryType.VIDEO, SmbEntryTypeClassifier.classify("clip.rMvB", false))
        assertEquals(SmbEntryType.VIDEO, SmbEntryTypeClassifier.classify("clip.VRO", false))
        assertTrue(SmbEntry("movie.MP4", false, 1L, 2L).isVideo())
    }

    @Test
    fun `文本图片音频字幕和普通压缩包分别归类`() {
        assertEquals(SmbEntryType.DOCUMENT, SmbEntryTypeClassifier.classify("note.TXT", false))
        assertEquals(SmbEntryType.IMAGE, SmbEntryTypeClassifier.classify("photo.WebP", false))
        assertEquals(SmbEntryType.AUDIO, SmbEntryTypeClassifier.classify("song.FLAC", false))
        assertEquals(SmbEntryType.SUBTITLE, SmbEntryTypeClassifier.classify("movie.SRT", false))
        assertEquals(SmbEntryType.ARCHIVE, SmbEntryTypeClassifier.classify("backup.TAR", false))
    }

    @Test
    fun `分卷压缩包按名称模式归类`() {
        assertEquals(SmbEntryType.ARCHIVE, SmbEntryTypeClassifier.classify("set.7z.001", false))
        assertEquals(SmbEntryType.ARCHIVE, SmbEntryTypeClassifier.classify("set.Z01", false))
        assertEquals(SmbEntryType.ARCHIVE, SmbEntryTypeClassifier.classify("set.r00", false))
        assertEquals(SmbEntryType.ARCHIVE, SmbEntryTypeClassifier.classify("set.part01.rar", false))
    }

    @Test
    fun `目录优先于同名文件扩展名`() {
        assertEquals(SmbEntryType.DIRECTORY, SmbEntryTypeClassifier.classify("folder.mp4", true))
        assertFalse(SmbEntry("folder.mp4", true, 0L, 0L).isVideo())
    }

    @Test
    fun `未知文件归类为普通文件`() {
        assertEquals(SmbEntryType.OTHER, SmbEntryTypeClassifier.classify("unknown.bin", false))
    }
}
