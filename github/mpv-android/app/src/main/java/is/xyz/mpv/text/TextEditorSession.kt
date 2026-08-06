package `is`.xyz.mpv.text

import `is`.xyz.mpv.smb.SmbFileIdentity
import `is`.xyz.mpv.smb.SmbTimestamp
import `is`.xyz.mpv.smb.SmbWireFileType

data class TextFileFingerprint(
    val type: SmbWireFileType,
    val size: Long,
    val mtime: SmbTimestamp,
    val changeTime: SmbTimestamp,
    val fileIdentity: SmbFileIdentity,
    val storageIdentity: String?,
    val sha256: String
)

enum class TextPresence { PRESENT, ABSENT }

data class TextVersion(
    val presence: TextPresence,
    val fingerprint: TextFileFingerprint?
)

data class TextFileReadResult(
    val code: Int,
    val decoded: DecodedText? = null,
    val fingerprint: TextFileFingerprint? = null,
    val parentDirectoryIndex: SmbFileIdentity = SmbFileIdentity.unavailable(),
    val parentStorageIdentity: String? = null
)

/** 编辑正文只存在进程内会话，不实现 Parcelable，也不进入 SavedState/Intent。 */
class TextEditorSession(
    val rootId: Long,
    val path: String,
    val parentStorageIdentity: String?,
    val parentDirectoryIndex: SmbFileIdentity
) {
    private var document: DecodedText? = null
    private var baseline: TextVersion? = null
    private var content: String = ""
    private var dirtyValue = false
    private var savingValue = false
    private var generationValue = 0L

    val text: String get() = content
    val decoded: DecodedText? get() = document
    val baselineVersion: TextVersion? get() = baseline
    val dirty: Boolean get() = dirtyValue
    val saving: Boolean get() = savingValue
    val generation: Long get() = generationValue

    fun acceptRead(decodedText: DecodedText, fingerprint: TextFileFingerprint) {
        document = decodedText
        content = decodedText.text
        baseline = TextVersion(TextPresence.PRESENT, fingerprint)
        dirtyValue = false
        generationValue++
    }

    fun acceptAbsent(decodedText: DecodedText = DecodedText("", TextEncoding.UTF8, false, TextLineEnding.NONE, true)) {
        document = decodedText
        content = ""
        baseline = TextVersion(TextPresence.ABSENT, null)
        dirtyValue = false
        generationValue++
    }

    fun edit(value: String): Boolean {
        if (document?.editable != true || savingValue) return false
        content = value
        dirtyValue = true
        return true
    }

    fun markDirty(): Boolean {
        if (document?.editable != true || savingValue) return false
        dirtyValue = true
        return true
    }

    fun beginSave(): Boolean {
        if (!dirtyValue || savingValue || document?.editable != true) return false
        savingValue = true
        return true
    }

    fun finishSave(result: TextSaveOutcome) {
        savingValue = false
        if (result is TextSaveOutcome.Saved) {
            baseline = TextVersion(TextPresence.PRESENT, result.fingerprint)
            dirtyValue = false
            val previousLineEnding = document?.lineEnding ?: TextLineEnding.NONE
            document = document?.copy(
                text = content,
                encoding = result.encoding,
                utf8Bom = result.utf8Bom,
                lineEnding = if (previousLineEnding == TextLineEnding.NONE) {
                    TextCodec.detectLineEnding(content)
                } else {
                    previousLineEnding
                },
                editable = true
            )
            generationValue++
        } else if (result is TextSaveOutcome.CommittedWarning) {
            // 提交事实优先：即使复读/清理失败，也不能保留 dirty 诱导用户重复覆盖。
            dirtyValue = false
            generationValue++
        }
    }

    fun abortSave() {
        savingValue = false
    }

    fun abandonEdits() {
        content = document?.text ?: ""
        dirtyValue = false
    }

    fun invalidateLateResult(resultGeneration: Long): Boolean = resultGeneration == generationValue
}
