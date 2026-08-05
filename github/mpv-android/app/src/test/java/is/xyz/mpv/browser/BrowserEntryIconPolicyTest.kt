package `is`.xyz.mpv.browser

import `is`.xyz.mpv.R
import `is`.xyz.mpv.smb.SmbEntryType
import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserEntryIconPolicyTest {

    @Test
    fun `每种文件类型都有稳定占位图标`() {
        assertEquals(R.drawable.ic_folder_white_48dp, BrowserEntryIconPolicy.placeholder(SmbEntryType.DIRECTORY))
        assertEquals(R.drawable.ic_file_video_24dp, BrowserEntryIconPolicy.placeholder(SmbEntryType.VIDEO))
        assertEquals(R.drawable.ic_audiotrack_black_24dp, BrowserEntryIconPolicy.placeholder(SmbEntryType.AUDIO))
        assertEquals(R.drawable.ic_file_image_24dp, BrowserEntryIconPolicy.placeholder(SmbEntryType.IMAGE))
        assertEquals(R.drawable.ic_subtitles_black_24dp, BrowserEntryIconPolicy.placeholder(SmbEntryType.SUBTITLE))
        assertEquals(R.drawable.ic_file_text_24dp, BrowserEntryIconPolicy.placeholder(SmbEntryType.DOCUMENT))
        assertEquals(R.drawable.ic_file_archive_24dp, BrowserEntryIconPolicy.placeholder(SmbEntryType.ARCHIVE))
        assertEquals(R.drawable.ic_file_generic_24dp, BrowserEntryIconPolicy.placeholder(SmbEntryType.OTHER))
    }
}
