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
            bindSession()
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
        session?.let(::RetainedState)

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
                textWatcher = SimpleTextWatcher { value ->
                    if (current.edit(value)) saveButton.isEnabled = true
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

    private fun save() {
        val current = session ?: return
        if (loading || current.saving) return
        lifecycleScope.launch {
            saveButton.isEnabled = false
            when (val result = TextSaveCoordinator(repo.textSaveGateway()).save(current)) {
                is TextSaveOutcome.Saved -> {
                    setResult(RESULT_OK)
                    Toast.makeText(this@TextEditorActivity, R.string.text_editor_saved, Toast.LENGTH_SHORT).show()
                    saveButton.isEnabled = false
                    finish()
                }
                is TextSaveOutcome.Failed -> {
                    Toast.makeText(this@TextEditorActivity, getString(R.string.text_editor_save_failed, errorText(result.code)), Toast.LENGTH_LONG).show()
                    saveButton.isEnabled = current.dirty
                }
                else -> saveButton.isEnabled = current.dirty
            }
        }
    }

    private fun handleBack() {
        val current = session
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

    private data class RetainedState(val session: TextEditorSession)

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

    private class SimpleTextWatcher(private val changed: (String) -> Unit) : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = changed(s?.toString().orEmpty())
        override fun afterTextChanged(s: android.text.Editable?) = Unit
    }

    companion object {
        const val EXTRA_ROOT_ID = "extra_text_root_id"
        const val EXTRA_PATH = "extra_text_path"
    }
}
