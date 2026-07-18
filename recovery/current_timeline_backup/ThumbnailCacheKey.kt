package `is`.xyz.mpv.timeline

import java.security.MessageDigest

internal object PathRedactor {
    private val userPassRegex = Regex("(://[^:/@]+):[^@/]+@")
    private val passwordQueryRegex = Regex("(password=)(?!\\*\\*\\*)[^&]+", RegexOption.IGNORE_CASE)

    fun redact(path: String): String {
        var p = userPassRegex.replace(path, "$1@")
        p = passwordQueryRegex.replace(p, "$1***")
        return p
    }

    fun containsCredentials(path: String): Boolean {
        return userPassRegex.containsMatchIn(path) ||
            passwordQueryRegex.containsMatchIn(path)
    }
}

/**
 * 缩略图缓存键：禁止含密码；指纹含路径/大小/mtime/缩放桶/时间桶/尺寸。
 * 请用 [create] 构造，内部强制 [PathRedactor.redact]。
 */
@ConsistentCopyVisibility
data class ThumbnailCacheKey private constructor(
    val connectionId: String,
    val share: String,
    val pathRedacted: String,
    val sizeBytes: Long,
    val mtimeMs: Long,
    val densityBucket: Int,
    val timeBucketSec: Long,
    val outW: Int,
    val outH: Int
) {
    fun fingerprint(): String {
        val raw = listOf(
            connectionId,
            share,
            pathRedacted,
            sizeBytes.toString(),
            mtimeMs.toString(),
            densityBucket.toString(),
            timeBucketSec.toString(),
            outW.toString(),
            outH.toString()
        ).joinToString("|")
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(raw.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    override fun toString(): String =
        "ThumbnailCacheKey(connectionId=$connectionId, share=$share, pathRedacted=$pathRedacted, " +
            "sizeBytes=$sizeBytes, mtimeMs=$mtimeMs, densityBucket=$densityBucket, " +
            "timeBucketSec=$timeBucketSec, outW=$outW, outH=$outH)"

    companion object {
        /** @throws IllegalArgumentException 脱敏后仍含凭证形态 */
        fun create(
            connectionId: String,
            share: String,
            path: String,
            sizeBytes: Long,
            mtimeMs: Long,
            densityBucket: Int,
            timeBucketSec: Long,
            outW: Int,
            outH: Int
        ): ThumbnailCacheKey {
            val redacted = PathRedactor.redact(path)
            require(!PathRedactor.containsCredentials(redacted)) {
                "pathRedacted must not contain credentials"
            }
            return ThumbnailCacheKey(
                connectionId = connectionId,
                share = share,
                pathRedacted = redacted,
                sizeBytes = sizeBytes,
                mtimeMs = mtimeMs,
                densityBucket = densityBucket,
                timeBucketSec = timeBucketSec,
                outW = outW,
                outH = outH
            )
        }
    }
}
