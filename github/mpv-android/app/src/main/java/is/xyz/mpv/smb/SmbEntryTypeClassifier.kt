package `is`.xyz.mpv.smb

import java.util.Locale

enum class SmbEntryType {
    DIRECTORY,
    VIDEO,
    AUDIO,
    IMAGE,
    SUBTITLE,
    DOCUMENT,
    ARCHIVE,
    OTHER,
}

object SmbEntryTypeClassifier {
    fun classify(entry: SmbEntry): SmbEntryType = classify(entry.name, entry.isDirectory)

    fun classify(name: String, isDirectory: Boolean): SmbEntryType {
        if (isDirectory) return SmbEntryType.DIRECTORY

        val normalizedName = name.substringAfterLast('/').lowercase(Locale.ROOT)
        if (SPLIT_ARCHIVE_PATTERNS.any { it.matches(normalizedName) }) {
            return SmbEntryType.ARCHIVE
        }

        val extension = normalizedName.substringAfterLast('.', "")
        return when {
            extension in VIDEO_EXTENSIONS -> SmbEntryType.VIDEO
            extension in AUDIO_EXTENSIONS -> SmbEntryType.AUDIO
            extension in IMAGE_EXTENSIONS -> SmbEntryType.IMAGE
            extension in SUBTITLE_EXTENSIONS -> SmbEntryType.SUBTITLE
            extension in DOCUMENT_EXTENSIONS -> SmbEntryType.DOCUMENT
            extension in ARCHIVE_EXTENSIONS -> SmbEntryType.ARCHIVE
            else -> SmbEntryType.OTHER
        }
    }

    private val SPLIT_ARCHIVE_PATTERNS = listOf(
        Regex(""".*\.7z\.\d{3}$"""),
        Regex(""".*\.z\d{2}$"""),
        Regex(""".*\.r\d{2}$"""),
        Regex(""".*\.part\d+\.rar$"""),
    )

    private val VIDEO_EXTENSIONS = setOf(
        "3g2", "3gp", "amv", "asf", "avi", "divx", "dv", "f4v", "flv",
        "m2t", "m2ts", "m4v", "mkv", "mov", "mp4", "mpe", "mpeg", "mpg",
        "mts", "mxf", "nut", "ogm", "ogv", "qt", "rm", "rmvb", "ts", "vob",
        "vro", "webm", "wmv", "y4m",
    )

    private val AUDIO_EXTENSIONS = setOf(
        "aac", "ac3", "aif", "aiff", "alac", "ape", "dts", "flac", "m4a",
        "mka", "mp2", "mp3", "oga", "ogg", "opus", "wav", "wma",
    )

    private val IMAGE_EXTENSIONS = setOf(
        "avif", "bmp", "gif", "heic", "heif", "jpeg", "jpg", "png", "svg",
        "tif", "tiff", "webp",
    )

    private val SUBTITLE_EXTENSIONS = setOf(
        "ass", "idx", "lrc", "smi", "srt", "ssa", "sub", "sup", "vtt",
    )

    private val DOCUMENT_EXTENSIONS = setOf(
        "cfg", "conf", "csv", "doc", "docx", "epub", "htm", "html", "ini",
        "json", "log", "md", "nfo", "odt", "pdf", "ppt", "pptx", "rtf", "tex",
        "txt", "xls", "xlsx", "xml", "yaml", "yml",
    )

    private val ARCHIVE_EXTENSIONS = setOf(
        "7z", "bz2", "cab", "gz", "iso", "rar", "tar", "tbz", "tbz2", "tgz",
        "txz", "xz", "zip", "zipx", "zst",
    )
}
