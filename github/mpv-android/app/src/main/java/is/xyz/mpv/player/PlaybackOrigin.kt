package `is`.xyz.mpv.player

import `is`.xyz.mpv.smb.SmbPathPolicy
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

// 当前媒体来源与删除能力。解析不访问文件、ContentProvider 或 SMB 网络。
data class PlaybackOrigin(
    val uri: String,
    val kind: Kind,
    val rootId: Long?,
    val mediaPath: String?,
    val parentPath: String?,
    val parentUri: String?,
    val displayName: String,
    val deleteMode: DeleteMode,
) {
    enum class Kind { SMB, FILE, CONTENT }

    // SMB 的具体模式由根配置决定；此处只表示来源可交给 SMB 删除管线。
    enum class DeleteMode { SMB, PERMANENT, NONE }

    data class DeleteAccess(
        val fileExists: Boolean = false,
        val fileWritable: Boolean = false,
        val fileIsDirectory: Boolean = false,
        val contentCanDelete: Boolean = false,
        val contentParentUri: String? = null,
        val contentIsDirectory: Boolean = false,
    )

    sealed class ParseResult {
        data class Valid(val origin: PlaybackOrigin) : ParseResult()
        data class Invalid(val reason: String) : ParseResult()
    }

    val canDelete: Boolean
        get() = deleteMode != DeleteMode.NONE

    companion object {
        fun parse(uri: String, access: DeleteAccess = DeleteAccess()): ParseResult {
            if (uri.isBlank() || uri.any { it == '\u0000' }) {
                return ParseResult.Invalid("empty or NUL URI")
            }
            return when {
                uri.startsWith(SMB_PREFIX) -> parseSmb(uri)
                uri.startsWith("file://") -> parseFile(uri, access)
                uri.startsWith("content://") -> parseContent(uri, access)
                else -> ParseResult.Invalid("unsupported URI scheme")
            }
        }

        private fun parseSmb(uri: String): ParseResult {
            if (uri.contains('?') || uri.contains('#')) {
                return ParseResult.Invalid("SMB URI must not contain query or fragment")
            }
            val rest = uri.removePrefix(SMB_PREFIX)
            val slash = rest.indexOf('/')
            if (slash <= 1 || slash == rest.lastIndex) {
                return ParseResult.Invalid("SMB URI has no media path")
            }
            val rootToken = rest.substring(0, slash)
            if (!rootToken.matches(Regex("r[1-9][0-9]*"))) {
                return ParseResult.Invalid("invalid SMB rootId")
            }
            val rootId = rootToken.substring(1).toLongOrNull()
                ?: return ParseResult.Invalid("invalid SMB rootId")
            val rawPath = rest.substring(slash + 1)
            val path = decode(rawPath) ?: return ParseResult.Invalid("invalid encoded SMB path")
            if (path.isEmpty() || path.startsWith('/') || path.endsWith('/') || !SmbPathPolicy.isSafePath(path)) {
                return ParseResult.Invalid("unsafe SMB media path")
            }
            val lastSlash = path.lastIndexOf('/')
            val parent = if (lastSlash < 0) "" else path.substring(0, lastSlash)
            return ParseResult.Valid(
                PlaybackOrigin(
                    uri = uri,
                    kind = Kind.SMB,
                    rootId = rootId,
                    mediaPath = path,
                    parentPath = parent,
                    parentUri = null,
                    displayName = path.substring(lastSlash + 1),
                    deleteMode = DeleteMode.SMB,
                ),
            )
        }

        private fun parseFile(uri: String, access: DeleteAccess): ParseResult {
            if (uri.contains('?') || uri.contains('#')) {
                return ParseResult.Invalid("file URI must not contain query or fragment")
            }
            val path = decode(uri.removePrefix("file://"))
                ?: return ParseResult.Invalid("invalid encoded file path")
            if (path.isEmpty() || !path.startsWith('/') || access.fileIsDirectory) {
                return ParseResult.Invalid("file URI is not a media file")
            }
            val lastSlash = path.lastIndexOf('/')
            val parent = if (lastSlash < 0) "" else path.substring(0, lastSlash)
            return ParseResult.Valid(
                PlaybackOrigin(
                    uri = uri,
                    kind = Kind.FILE,
                    rootId = null,
                    mediaPath = path,
                    parentPath = parent,
                    parentUri = null,
                    displayName = path.substring(lastSlash + 1),
                    deleteMode = if (access.fileExists && access.fileWritable) {
                        DeleteMode.PERMANENT
                    } else {
                        DeleteMode.NONE
                    },
                ),
            )
        }

        private fun parseContent(uri: String, access: DeleteAccess): ParseResult {
            if (uri.contains('?') || uri.contains('#')) {
                return ParseResult.Invalid("content URI must not contain query or fragment")
            }
            val body = uri.removePrefix("content://")
            val displayName = decode(body.substringAfterLast('/')) ?: ""
            if (displayName.isEmpty() || access.contentIsDirectory) {
                return ParseResult.Invalid("content URI has no media name")
            }
            val parentUri = access.contentParentUri?.takeIf { it.isNotBlank() }
            return ParseResult.Valid(
                PlaybackOrigin(
                    uri = uri,
                    kind = Kind.CONTENT,
                    rootId = null,
                    mediaPath = null,
                    parentPath = null,
                    parentUri = parentUri,
                    displayName = displayName,
                    deleteMode = if (access.contentCanDelete && parentUri != null) {
                        DeleteMode.PERMANENT
                    } else {
                        DeleteMode.NONE
                    },
                ),
            )
        }

        private fun decode(value: String): String? = try {
            // URI 路径中的加号是合法文件名字符，不能按表单编码转换为空格。
            URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            null
        }

        private const val SMB_PREFIX = "nassmb://smb/"
    }
}
