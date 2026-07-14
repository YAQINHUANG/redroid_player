package com.redroid.player.poc_libvlc

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import java.io.File

/**
 * LibVLC 最小宿主 POC Activity。
 *
 * 支持 ACTION_VIEW 的 file:// 与 content:// URI 输入，无 URI 时回退到测试固定路径。
 * 区分用户主动 Pause/Stop 与 Activity 暂停，Surface 绑定幂等，状态可跨重建恢复。
 */
class MainActivity : AppCompatActivity(), SurfaceHolder.Callback, MediaPlayer.EventListener {

    companion object {
        private const val TAG = "PocLibVLC"
        private const val TEST_FILE = "/data/local/tmp/test_4k.hevc.mp4"
        private const val STATE_URI = "state_uri"
        private const val STATE_TIME = "state_time"
        private const val STATE_WAS_PLAYING = "state_was_playing"
    }

    private lateinit var surfaceView: SurfaceView
    private lateinit var btnPlay: Button
    private lateinit var btnPause: Button
    private lateinit var btnStop: Button
    private lateinit var btnSeek: Button

    private var libvlc: LibVLC? = null
    private var mediaPlayer: MediaPlayer? = null
    private var media: Media? = null
    private var contentPfd: ParcelFileDescriptor? = null
    private var surfaceReady = false
    private var pendingPlay = false
    private var hasMedia = false
    private var wasPlayingBeforePause = false
    private var currentUri: Uri? = null
    private var pendingSeekTime = -1L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        surfaceView = findViewById(R.id.surfaceView)
        btnPlay = findViewById(R.id.btnPlay)
        btnPause = findViewById(R.id.btnPause)
        btnStop = findViewById(R.id.btnStop)
        btnSeek = findViewById(R.id.btnSeek)

        surfaceView.holder.addCallback(this)

        // -vvv: verbose日志用于硬解码器探测
        // --avcodec-hw=mediacodec: avcodec模块优先使用MediaCodec硬解
        // --codec=mediacodec_ndk,mediacodec_jni,all: 独立MediaCodec解码器模块优先于avcodec软解
        val options = arrayListOf("--aout=opensles", "-vvv", "--avcodec-hw=mediacodec", "--codec=mediacodec_ndk,mediacodec_jni,all")
        libvlc = LibVLC(this, options)
        mediaPlayer = MediaPlayer(libvlc!!).apply { setEventListener(this@MainActivity) }

        btnPlay.setOnClickListener { play() }
        btnPause.setOnClickListener {
            wasPlayingBeforePause = false
            mediaPlayer?.pause()
        }
        btnStop.setOnClickListener { stop() }
        btnSeek.setOnClickListener {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) {
                    mp.setTime(30000L)
                    Toast.makeText(this, "Seek to 30s", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Not playing, cannot seek", Toast.LENGTH_SHORT).show()
                }
            }
        }

        // 恢复重建前的状态
        if (savedInstanceState != null) {
            savedInstanceState.getString(STATE_URI)?.let { currentUri = Uri.parse(it) }
            pendingSeekTime = savedInstanceState.getLong(STATE_TIME, -1L)
            wasPlayingBeforePause = savedInstanceState.getBoolean(STATE_WAS_PLAYING, false)
        }

        // 处理启动 Intent（ACTION_VIEW）
        handleIntent(intent)

        // Surface 预绑定（幂等：bindSurface 内部有 surfaceReady 守卫）
        if (surfaceView.holder.surface?.isValid == true && !surfaceReady) {
            Log.d(TAG, "Surface already valid on register, binding immediately")
            bindSurface()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /**
     * 解析 ACTION_VIEW Intent 中的 URI，对 content:// 持久化读取权限。
     * 收到外部 URI 后自动触发播放（ACTION_VIEW 的标准行为）。
     */
    private fun handleIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        currentUri = uri
        Log.d(TAG, "handleIntent: uri=$uri scheme=${uri.scheme}")
        if (uri.scheme == "content") {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: SecurityException) {
                Log.w(TAG, "Cannot persist URI permission for $uri", e)
            }
        }
        play()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        currentUri?.let { outState.putString(STATE_URI, it.toString()) }
        outState.putLong(STATE_TIME, mediaPlayer?.time ?: -1L)
        outState.putBoolean(STATE_WAS_PLAYING, wasPlayingBeforePause)
    }

    private fun bindSurface() {
        if (surfaceReady) return
        val mp = mediaPlayer ?: return
        val holder = surfaceView.holder
        val vout = mp.vlcVout
        vout.setVideoSurface(holder.surface, holder)
        vout.attachViews()
        vout.setWindowSize(holder.surfaceFrame.width(), holder.surfaceFrame.height())
        surfaceReady = true
        Log.d(TAG, "Surface bound")
        if (pendingPlay) {
            pendingPlay = false
            startPlayback()
        }
    }

    private fun play() {
        val uri = currentUri
        if (uri != null) {
            playUri(uri)
        } else {
            playTestFile()
        }
    }

    /**
     * 播放外部传入的 file:// 或 content:// URI。
     *
     * content:// 通过 ContentResolver.openFileDescriptor 取得 FileDescriptor 后构造 Media，
     * 避免底层 VLC access 模块不识别 Android content scheme 导致 MRL 打开失败。
     * ParcelFileDescriptor 引用由本 Activity 持有，在 media 释放后关闭。
     */
    private fun playUri(uri: Uri) {
        releaseMedia()
        when (uri.scheme) {
            "file" -> {
                val path = uri.path
                if (path == null || !File(path).exists()) {
                    showError("File not found: $path")
                    return
                }
                media = Media(libvlc!!, uri)
            }
            "content" -> {
                var pfd: ParcelFileDescriptor? = null
                try {
                    pfd = contentResolver.openFileDescriptor(uri, "r")
                    if (pfd == null) {
                        showError("Cannot open content: null FD for $uri")
                        return
                    }
                    contentPfd = pfd
                    media = Media(libvlc!!, pfd.fileDescriptor)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to open content URI: $uri", e)
                    try { pfd?.close() } catch (ce: Exception) { Log.e(TAG, "Error closing PFD on failure", ce) }
                    contentPfd = null
                    showError("Cannot open content: ${e.message}")
                    return
                }
            }
            else -> {
                showError("Unsupported URI scheme: ${uri.scheme}")
                return
            }
        }
        attachMediaAndPlay()
    }

    /**
     * 无外部 URI 时回退到测试固定路径（仅用于 ADB 推送的场景）。
     */
    private fun playTestFile() {
        releaseMedia()
        val file = File(TEST_FILE)
        if (!file.exists()) {
            showError("Test file not found: $TEST_FILE")
            return
        }
        media = Media(libvlc!!, Uri.fromFile(file))
        attachMediaAndPlay()
    }

    private fun attachMediaAndPlay() {
        mediaPlayer!!.media = media
        hasMedia = true
        if (!surfaceReady) {
            pendingPlay = true
            Log.d(TAG, "Surface not ready, pending play")
            Toast.makeText(this, "Waiting for surface...", Toast.LENGTH_SHORT).show()
            return
        }
        startPlayback()
    }

    private fun startPlayback() {
        Log.d(TAG, "Starting playback")
        mediaPlayer!!.play()
        if (pendingSeekTime > 0) {
            mediaPlayer!!.setTime(pendingSeekTime)
            Log.d(TAG, "Restored seek time: $pendingSeekTime")
            pendingSeekTime = -1L
        }
    }

    private fun stop() {
        wasPlayingBeforePause = false
        mediaPlayer?.stop()
        Log.d(TAG, "Playback stopped")
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        Log.d(TAG, "surfaceCreated")
        bindSurface()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        Log.d(TAG, "surfaceChanged: ${width}x${height}")
        mediaPlayer?.vlcVout?.setWindowSize(width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        Log.d(TAG, "surfaceDestroyed")
        surfaceReady = false
        pendingPlay = false
        val mp = mediaPlayer ?: return
        try {
            mp.vlcVout.detachViews()
        } catch (e: Exception) {
            Log.e(TAG, "Error detaching views on surfaceDestroyed", e)
        }
    }

    override fun onEvent(event: MediaPlayer.Event) {
        when (event.type) {
            MediaPlayer.Event.Playing -> {
                Log.d(TAG, "Event: Playing")
                runOnUiThread { Toast.makeText(this, "Playing", Toast.LENGTH_SHORT).show() }
            }
            MediaPlayer.Event.Paused -> Log.d(TAG, "Event: Paused")
            MediaPlayer.Event.Stopped -> Log.d(TAG, "Event: Stopped")
            MediaPlayer.Event.EndReached -> {
                Log.d(TAG, "Event: EndReached")
                wasPlayingBeforePause = false
                runOnUiThread { Toast.makeText(this, "End Reached", Toast.LENGTH_SHORT).show() }
            }
            MediaPlayer.Event.EncounteredError -> {
                Log.e(TAG, "Event: EncounteredError")
                runOnUiThread { Toast.makeText(this, "Playback Error!", Toast.LENGTH_LONG).show() }
            }
            MediaPlayer.Event.Buffering -> Log.d(TAG, "Event: Buffering ${event.buffering}%")
            MediaPlayer.Event.TimeChanged -> Log.v(TAG, "TimeChanged: ${event.timeChanged}")
            MediaPlayer.Event.PositionChanged -> Log.v(TAG, "PositionChanged: ${event.positionChanged}")
            else -> Log.d(TAG, "Event: type=${event.type}")
        }
    }

    override fun onPause() {
        super.onPause()
        mediaPlayer?.let { mp ->
            if (mp.isPlaying) {
                wasPlayingBeforePause = true
                mp.pause()
                Log.d(TAG, "onPause: paused playback")
            } else {
                wasPlayingBeforePause = false
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!hasMedia || !wasPlayingBeforePause || !surfaceReady) {
            return
        }
        mediaPlayer?.let { mp ->
            if (!mp.isPlaying) {
                mp.play()
                Log.d(TAG, "onResume: resumed playback")
            }
        }
        wasPlayingBeforePause = false
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "onDestroy")
        releaseMediaPlayer()
        releaseMedia()
        try {
            libvlc?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing LibVLC", e)
        }
        libvlc = null
        surfaceReady = false
    }

    /**
     * 分步释放 MediaPlayer，避免单一 try-catch 吞掉后续清理导致 native 资源泄漏。
     */
    private fun releaseMediaPlayer() {
        val mp = mediaPlayer ?: return
        try { mp.stop() } catch (e: Exception) { Log.e(TAG, "Error stopping MediaPlayer", e) }
        try { mp.setEventListener(null) } catch (e: Exception) { Log.e(TAG, "Error removing listener", e) }
        try { mp.vlcVout.detachViews() } catch (e: Exception) { Log.e(TAG, "Error detaching views", e) }
        try { mp.release() } catch (e: Exception) { Log.e(TAG, "Error releasing MediaPlayer", e) }
        mediaPlayer = null
    }

    private fun releaseMedia() {
        try { media?.release() } catch (e: Exception) { Log.e(TAG, "Error releasing Media", e) }
        media = null
        hasMedia = false
        try { contentPfd?.close() } catch (e: Exception) { Log.e(TAG, "Error closing contentPfd", e) }
        contentPfd = null
    }

    private fun showError(msg: String) {
        Log.e(TAG, msg)
        runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
    }
}
