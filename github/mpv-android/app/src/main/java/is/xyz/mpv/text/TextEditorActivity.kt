package `is`.xyz.mpv.text

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.R
import `is`.xyz.mpv.data.KeystoreCrypto
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.security.SecureWindowLease
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 应用内 SMB TXT 查看器。正文只保存在本 Activity/进程内会话，Intent 仅携带 rootId/path。
 */
class TextEditorActivity : AppCompatActivity() {
    private lateinit var content: FrameLayout
    private lateinit var saveButton: Button
    private var editor: EditText? = null
    private var textWatcher: android.text.TextWatcher? = null
    private var session: TextEditorSession? = null
    private var saveOperation: SaveOperation? = null
    private var secureLease: SecureWindowLease? = null
    private var loading = true

    private val repo by lazy {
        SmbRepository(ManualSmbRootDao(applicationContext), KeystoreCrypto)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        secureLease = SecureWindowLease.acquire(window)
        setContentView(createShell())
        onBackPressedDispatcher.addCallback(this) { handleBack() }

        val rootId = intent.getLongExtra(EXTRA_ROOT_ID, -1L)
        val path = intent.getStringExtra(EXTRA_PATH)
        if (rootId <= 0L || path == null || !TextFilePolicy.isEligiblePath(path)) {
            finish()
            return
        }

        val retained = lastCustomNonConfigurationInstance as? RetainedState
        if (retained != null && retained.session.rootId == rootId && retained.session.path == path) {
            session = retained.session
            saveOperation = retained.saveOperation
            bindSession()
            observeSaveOperation()
        } else {
            lifecycleScope.launch {
                val result = repo.readTextFile(rootId, path)
                if (isFinishing || isDestroyed) return@launch
                if (result.code != SmbErrorCode.OK || result.decoded == null || result.fingerprint == null) {
                    showError(result.code)
                    return@launch
                }
                session = TextEditorSession(
                    rootId = rootId,
                    path = path,
                    parentStorageIdentity = result.parentStorageIdentity,
                    parentDirectoryIndex = result.parentDirectoryIndex,
                ).also { it.acceptRead(result.decoded, result.fingerprint) }
                bindSession()
            }
        }
    }

    override fun onRetainCustomNonConfigurationInstance(): Any? =
        session?.let { current ->
            if (!current.saving && current.dirty) {
                current.edit(editor?.text?.toString().orEmpty())
            }
            RetainedState(current, saveOperation)
        }

    override fun onDestroy() {
        editor?.let { view ->
            textWatcher?.let(view::removeTextChangedListener)
            view.setText("")
        }
        textWatcher = null
        editor = null
        content.removeAllViews()
        secureLease?.close()
        secureLease = null
        super.onDestroy()
    }

    private fun createShell(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.ui_bg))
            isSaveEnabled = false
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(8), 0)
            setBackgroundColor(ContextCompat.getColor(context, R.color.ui_bar_dark))
            isSaveEnabled = false
        }
        val back = Button(this).apply {
            text = getString(R.string.browser_back)
            setTextColor(ContextCompat.getColor(context, R.color.ui_bar_on_dark))
            setOnClickListener { handleBack() }
            isSaveEnabled = false
        }
        toolbar.addView(back, LinearLayout.LayoutParams(dp(72), dp(48)))
        val title = TextView(this).apply {
            text = getString(R.string.text_editor_title)
            setTextColor(ContextCompat.getColor(context, R.color.ui_bar_on_dark))
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
            isSaveEnabled = false
        }
        toolbar.addView(title, LinearLayout.LayoutParams(0, dp(48), 1f))
        saveButton = Button(this).apply {
            text = getString(R.string.text_editor_save)
            setTextColor(ContextCompat.getColor(context, R.color.ui_bar_on_dark))
            isEnabled = false
            isSaveEnabled = false
            setOnClickListener { save() }
        }
        toolbar.addView(saveButton, LinearLayout.LayoutParams(dp(72), dp(48)))
        root.addView(toolbar, LinearLayout.LayoutParams(-1, dp(56)))
        content = FrameLayout(this).apply { isSaveEnabled = false }
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        showLoading()
        return root
    }

    private fun showLoading() {
        loading = true
        content.removeAllViews()
        content.addView(ProgressBar(this), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        saveButton.isEnabled = false
    }

    private fun bindSession() {
        val current = session ?: return
        val decoded = current.decoded ?: return
        loading = false
        content.removeAllViews()
        val status = TextView(this).apply {
            setTextColor(ContextCompat.getColor(context, R.color.ui_mut))
            setPadding(dp(16), dp(8), dp(16), dp(8))
            isSaveEnabled = false
        }
        val body = if (decoded.editable) {
            status.visibility = View.GONE
            EditText(this).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                gravity = Gravity.TOP or Gravity.START
                setText(current.text)
                setSelection(length())
                setPadding(dp(16), dp(12), dp(16), dp(12))
                isSaveEnabled = false
                editor = this
                textWatcher = SimpleTextWatcher {
                    if (current.markDirty()) saveButton.isEnabled = true
                }
                addTextChangedListener(textWatcher)
            }
        } else {
            status.text = if (decoded.lineEnding == TextLineEnding.MIXED) {
                getString(R.string.text_editor_mixed_line_endings)
            } else {
                getString(R.string.text_editor_read_only)
            }
            RecyclerView(this).apply {
                layoutManager = LinearLayoutManager(this@TextEditorActivity)
                adapter = ChunkAdapter(TextReadOnlyChunker.split(current.text))
                isSaveEnabled = false
            }
        }
        val scroll = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isSaveEnabled = false
        }
        scroll.addView(status, LinearLayout.LayoutParams(-1, -2))
        scroll.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        content.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        saveButton.isEnabled = current.dirty && decoded.editable
    }

    private fun save(forceVersion: TextVersion? = null) {
        val current = session ?: return
        if (loading || current.saving || saveOperation != null) return
        if (!current.edit(editor?.text?.toString().orEmpty())) return
        saveButton.isEnabled = false
        editor?.isEnabled = false
        saveOperation = SaveOperation(
            current,
            repo.textSaveGateway(),
            forceVersion
        )
        observeSaveOperation()
    }

    private fun observeSaveOperation() {
        val operation = saveOperation ?: return
        lifecycleScope.launch {
            val result = operation.result.await()
            if (saveOperation !== operation || isFinishing || isDestroyed || isChangingConfigurations) {
                return@launch
            }
            saveOperation = null
            operation.close()
            handleSaveOutcome(result)
        }
    }

    private fun handleSaveOutcome(result: TextSaveOutcome) {
        val current = session ?: return
        when (result) {
            is TextSaveOutcome.Saved -> {
                if (result.committedWithResidual) {
                    showCommittedWarning(result.residualPaths, result.warningCode)
                } else {
                    setResult(RESULT_OK)
                    Toast.makeText(this, R.string.text_editor_saved, Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
            is TextSaveOutcome.CommittedWarning ->
                showCommittedWarning(result.residualPaths, result.code)
            is TextSaveOutcome.Failed -> {
                val actual = result.actualVersion
                if (result.residualPaths.isEmpty() && result.code == SmbErrorCode.REMOTE_CHANGED && actual != null) {
                    showConflict(actual)
                } else {
                    if (result.residualPaths.isNotEmpty()) {
                        showSaveNeedsVerification(result)
                    } else {
                        Toast.makeText(
                            this,
                            getString(R.string.text_editor_save_failed, errorText(result.code)),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    editor?.isEnabled = true
                    saveButton.isEnabled = current.dirty
                }
            }
            else -> {
                editor?.isEnabled = true
                saveButton.isEnabled = current.dirty
            }
        }
    }

    private fun showConflict(actualVersion: TextVersion) {
        val absent = actualVersion.presence == TextPresence.ABSENT
        AlertDialog.Builder(this)
            .setTitle(R.string.text_editor_conflict_title)
            .setMessage(if (absent) R.string.text_editor_remote_deleted else R.string.text_editor_remote_changed)
            .setPositiveButton(
                if (absent) R.string.text_editor_recreate else R.string.text_editor_force_overwrite
            ) { _, _ -> save(actualVersion) }
            .setNegativeButton(R.string.browser_back) { _, _ ->
                editor?.isEnabled = true
                saveButton.isEnabled = session?.dirty == true
            }
            .show()
    }

    private fun showSaveNeedsVerification(result: TextSaveOutcome.Failed) {
        AlertDialog.Builder(this)
            .setTitle(R.string.text_editor_save_needs_verification_title)
            .setMessage(getString(
                R.string.text_editor_save_needs_verification,
                errorText(result.code),
                result.residualPaths.joinToString("\n")
            ))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun showCommittedWarning(residualPaths: List<String>, code: Int) {
        val paths = residualPaths.ifEmpty { listOf(getString(R.string.text_editor_residual_unknown)) }
        val detail = paths.joinToString("\n")
        val warning = if (code == SmbErrorCode.OK) {
            getString(R.string.text_editor_cleanup_incomplete)
        } else {
            errorText(code)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.text_editor_committed_warning_title)
            .setMessage(getString(R.string.text_editor_committed_warning, warning, detail))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                setResult(RESULT_OK)
                finish()
            }
            .setCancelable(false)
            .show()
    }

    private fun handleBack() {
        val current = session
        if (current?.saving == true || saveOperation != null) {
            Toast.makeText(this, R.string.text_editor_saving, Toast.LENGTH_SHORT).show()
            return
        }
        if (current == null || !current.dirty) {
            finish()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.text_editor_title)
            .setMessage(R.string.text_editor_unsaved)
            .setPositiveButton(R.string.text_editor_save) { _, _ -> save() }
            .setNegativeButton(R.string.text_editor_discard) { _, _ -> current.abandonEdits(); finish() }
            .setNeutralButton(R.string.browser_back, null)
            .show()
    }

    private fun showError(code: Int) {
        loading = false
        saveButton.isEnabled = false
        content.removeAllViews()
        content.addView(TextView(this).apply {
            text = getString(R.string.text_editor_load_failed, errorText(code))
            setTextColor(ContextCompat.getColor(context, R.color.ui_ink))
            setPadding(dp(24), dp(24), dp(24), dp(24))
            isSaveEnabled = false
        }, FrameLayout.LayoutParams(-1, -1))
    }

    private fun errorText(code: Int): String = when (code) {
        SmbErrorCode.AUTH_FAILED -> "身份验证失败"
        SmbErrorCode.PERMISSION_DENIED -> "权限被拒绝"
        SmbErrorCode.NOT_FOUND -> "未找到"
        SmbErrorCode.TIMEOUT -> "请求超时"
        SmbErrorCode.NETWORK -> "网络错误"
        SmbErrorCode.TOO_LARGE -> "文件超过大小限制"
        SmbErrorCode.UNSUPPORTED_ENCODING -> "不支持的文本编码"
        SmbErrorCode.BINARY_CONTENT -> "包含二进制控制字符"
        SmbErrorCode.REMOTE_CHANGED -> "远端文件已变化"
        SmbErrorCode.FILE_IN_USE -> "文件正在使用"
        SmbErrorCode.RECOVERY_UNTRUSTED -> "恢复状态不可信"
        else -> "错误码 $code"
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private data class RetainedState(
        val session: TextEditorSession,
        val saveOperation: SaveOperation?
    )

    /** 独立于 Activity 生命周期承载一次保存，旋转只会取消等待者，不会取消 SMB 提交。 */
    private class SaveOperation(
        session: TextEditorSession,
        gateway: TextSaveGateway,
        forceVersion: TextVersion?
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val result: Deferred<TextSaveOutcome> = scope.async {
            try {
                TextSaveCoordinator(gateway).save(session, forceVersion)
            } catch (_: CancellationException) {
                TextSaveOutcome.Failed(SmbErrorCode.CANCELED)
            } catch (_: Exception) {
                TextSaveOutcome.Failed(SmbErrorCode.UNKNOWN)
            }
        }.also { deferred -> deferred.invokeOnCompletion { scope.cancel() } }

        fun close() {
            scope.cancel()
        }
    }

    private class ChunkAdapter(private val chunks: List<TextChunk>) : RecyclerView.Adapter<ChunkViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChunkViewHolder =
            ChunkViewHolder(TextView(parent.context).apply {
                setTextColor(ContextCompat.getColor(context, R.color.ui_ink))
                setPadding(16, 4, 16, 4)
                isSaveEnabled = false
            })

        override fun onBindViewHolder(holder: ChunkViewHolder, position: Int) {
            holder.view.text = chunks[position].text
        }

        override fun getItemCount(): Int = chunks.size
    }

    private class ChunkViewHolder(val view: TextView) : RecyclerView.ViewHolder(view)

    private class SimpleTextWatcher(private val changed: () -> Unit) : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = changed()
        override fun afterTextChanged(s: android.text.Editable?) = Unit
    }

    companion object {
        const val EXTRA_ROOT_ID = "extra_text_root_id"
        const val EXTRA_PATH = "extra_text_path"
    }
}
