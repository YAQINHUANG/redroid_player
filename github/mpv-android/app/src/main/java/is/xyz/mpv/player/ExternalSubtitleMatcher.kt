package `is`.xyz.mpv.player

import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.smb.SmbUriBuilder
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 同目录外挂字幕自动匹配。
 *
 * 支持：nassmb://（SMB 同目录扫描）、file:// 或绝对路径（本地同目录扫描）。
 * 不支持：content://（SAF 一次性授权，无 list 权限），返回空。
 *
 * 优先级：完全匹配（video.srt）< 包含匹配（video.zh.srt）< 其他。
 * 排序后由调用方逐条 sub-add（auto）加载。
 */
class ExternalSubtitleMatcher(
    private val smbRepo: SmbRepository?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    suspend fun findCandidates(videoUri: String): List<String> = withContext(ioDispatcher) {
        when {
            videoUri.startsWith("nassmb://") -> findSmbCandidates(videoUri)
            videoUri.startsWith("file://") || File(videoUri).isAbsolute ->
                findLocalCandidates(videoUri)
            else -> emptyList()  // content:// 等不自动加载
        }
    }

    private suspend fun findSmbCandidates(uri: String): List<String> {
        val (rootId, path) = SmbUriBuilder.parse(uri)
        if (rootId == null) return emptyList()
        val smbRepo = this.smbRepo ?: return emptyList()
        // 用 missingDelimiterValue="" 处理根目录文件（path 无 '/'）
        val dirPath = path.substringBeforeLast('/', "")
        val entries = when (val r = smbRepo.listDir(rootId, dirPath)) {
            is SmbRepository.ListResult.Success -> r.entries
            is SmbRepository.ListResult.Error -> {
                Log.w(TAG, "SMB listDir failed for $dirPath: ${r.code}, skip external subtitle scan")
                return emptyList()
            }
        }
        val videoName = path.substringAfterLast('/').substringBeforeLast('.')
        return entries
            .filter { !it.isDirectory && it.name.startsWith("$videoName.") && it.name.isSubtitleExt() }
            .map { SmbUriBuilder.build(rootId, if (dirPath.isEmpty()) it.name else "$dirPath/${it.name}") }
            .sortedBy { matchPriority(it, videoName) }
            .take(MAX_CANDIDATES)
    }

    private fun findLocalCandidates(uri: String): List<String> {
        val filePath = uri.removePrefix("file://")
        val file = File(filePath)
        val parent = file.parentFile ?: return emptyList()
        val videoName = file.nameWithoutExtension
        return parent.listFiles()?.filter {
            it.isFile && it.name.startsWith("$videoName.") && it.name.isSubtitleExt()
        }?.map { "file://" + it.absolutePath.replace('\\', '/') }
            ?.sortedBy { matchPriority(it, videoName) }
            ?.take(MAX_CANDIDATES)
            ?: emptyList()
    }

    private fun matchPriority(subUri: String, videoName: String): Int {
        val subName = subUri.substringAfterLast('/').substringBeforeLast('.')
        return when {
            subName == videoName -> 0
            subName.startsWith("$videoName.") -> 1
            else -> 2
        }
    }

    companion object {
        private const val TAG = "ExternalSubMatcher"
        private const val MAX_CANDIDATES = 32
        private val SUB_EXTS = setOf("srt", "ass", "ssa", "sub", "vtt")

        private fun String.isSubtitleExt(): Boolean =
            substringAfterLast('.', "").lowercase() in SUB_EXTS

        /**
         * 过滤掉已加载的外挂字幕（按 URI 去重）。
         * 防止 Activity 重建或多次 START_FILE 时重复 sub-add 同一文件。
         *
         * @param candidates 候选 URI 列表
         * @param loadedUris mpv track-list 中已加载的 external-filename 集合
         */
        fun dedupe(candidates: List<String>, loadedUris: Set<String>): List<String> {
            val loaded = loadedUris.map(::normalizeUri).toSet()
            return candidates.filter { normalizeUri(it) !in loaded }
        }

        /**
         * `sub-add` 的 auto 模式只加载不强制选中；语言后缀写入轨道元数据，
         * 供 TrackPreferenceApplier 在异步 track-list 更新后稳定选择。
         */
        fun buildSubAddCommand(videoUri: String, subtitleUri: String): Array<String> {
            val language = inferLanguage(videoUri, subtitleUri)
            return if (language == null) {
                arrayOf("sub-add", subtitleUri, "auto")
            } else {
                arrayOf("sub-add", subtitleUri, "auto", "", language)
            }
        }

        private fun inferLanguage(videoUri: String, subtitleUri: String): String? {
            val videoName = videoUri.substringAfterLast('/').substringBeforeLast('.')
            val subtitleName = subtitleUri.substringAfterLast('/').substringBeforeLast('.')
            if (!subtitleName.startsWith("$videoName.")) return null
            val suffixes = subtitleName.removePrefix("$videoName.")
                .split('.')
                .map { it.lowercase() }
            val language = suffixes.firstOrNull {
                it !in SUBTITLE_MODIFIERS && LANGUAGE_TOKEN.matches(it)
            } ?: return null
            return LANGUAGE_ALIASES[language] ?: language
        }

        private fun normalizeUri(uri: String): String =
            uri.removePrefix("file://").replace('\\', '/')

        private val LANGUAGE_TOKEN = Regex("[a-z]{2,3}(?:-[a-z0-9]{2,8})?")
        private val SUBTITLE_MODIFIERS = setOf(
            "forced", "sdh", "cc", "hi", "signs", "commentary", "default"
        )
        private val LANGUAGE_ALIASES = mapOf(
            "en" to "eng",
            "ja" to "jpn",
            "jp" to "jpn",
            "ko" to "kor",
            "kr" to "kor"
        )
    }
}
