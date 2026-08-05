package `is`.xyz.mpv.browser

import androidx.annotation.DrawableRes
import `is`.xyz.mpv.R
import `is`.xyz.mpv.smb.SmbEntryType

object BrowserEntryIconPolicy {
    @DrawableRes
    fun placeholder(type: SmbEntryType): Int = when (type) {
        SmbEntryType.DIRECTORY -> R.drawable.ic_folder_white_48dp
        SmbEntryType.VIDEO -> R.drawable.ic_file_video_24dp
        SmbEntryType.AUDIO -> R.drawable.ic_audiotrack_black_24dp
        SmbEntryType.IMAGE -> R.drawable.ic_file_image_24dp
        SmbEntryType.SUBTITLE -> R.drawable.ic_subtitles_black_24dp
        SmbEntryType.DOCUMENT -> R.drawable.ic_file_text_24dp
        SmbEntryType.ARCHIVE -> R.drawable.ic_file_archive_24dp
        SmbEntryType.OTHER -> R.drawable.ic_file_generic_24dp
    }
}
