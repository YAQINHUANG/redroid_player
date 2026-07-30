package `is`.xyz.mpv

import `is`.xyz.mpv.player.DecodeModePanel
import `is`.xyz.mpv.diagnostics.DiagnosticsHudController
import `is`.xyz.mpv.diagnostics.MediaInfoPanel
import `is`.xyz.mpv.databinding.PlayerBinding
import `is`.xyz.mpv.player.AspectOptions
import `is`.xyz.mpv.player.AspectRotatePanel
import `is`.xyz.mpv.player.AudioTrackPanel
import `is`.xyz.mpv.player.ExternalSubtitleMatcher
import `is`.xyz.mpv.player.PendingTrackPreferenceAdd
import `is`.xyz.mpv.player.PlayerMenuPopup
import `is`.xyz.mpv.player.SeekController
import `is`.xyz.mpv.player.SpeedPanelController
import `is`.xyz.mpv.player.SpeedPresets
import `is`.xyz.mpv.player.SubtitleOptions
import `is`.xyz.mpv.player.SubtitlePanel
import `is`.xyz.mpv.player.TrackPreferenceApplier
import `is`.xyz.mpv.player.TrackPreferenceSelection
import `is`.xyz.mpv.player.TrackPreferenceSessionGate
import `is`.xyz.mpv.player.TrackPreferenceStore
import `is`.xyz.mpv.player.TrackIdentity
import `is`.xyz.mpv.player.TrackRow
import `is`.xyz.mpv.data.KeystoreCrypto
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.settings.PathRedactor
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.timeline.GestureLockOwner
import `is`.xyz.mpv.timeline.TimelineController
import `is`.xyz.mpv.timeline.TimelineGestureLock
import `is`.xyz.mpv.timeline.TimelinePlaybackSync
import `is`.xyz.mpv.timeline.TimelineStripView
import `is`.xyz.mpv.MPVLib.MpvEvent
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.app.ForegroundServiceStartNotAllowedException
import androidx.appcompat.app.AlertDialog
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.util.Log
import android.media.AudioManager
import android.net.Uri
import android.os.*
import android.preference.PreferenceManager.getDefaultSharedPreferences
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.DisplayMetrics
import android.util.Rational
import androidx.core.content.ContextCompat
import android.view.*
import android.view.ViewGroup.MarginLayoutParams
import android.widget.Button
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.addCallback
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.LayoutRes
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.media.AudioAttributesCompat
import androidx.media.AudioFocusRequestCompat
import androidx.media.AudioManagerCompat
import androidx.lifecycle.lifecycleScope
import java.io.File
import java.lang.IllegalArgumentException
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

typealias ActivityResultCallback = (Int, Intent?) -> Unit
typealias StateRestoreCallback = () -> Unit

class MPVActivity : AppCompatActivity(), MPVLib.EventObserver, TouchGesturesObserver {
    // for calls to eventUi() and eventPropertyUi()
    private val eventUiHandler = Handler(Looper.getMainLooper())
    // for use with fadeRunnable1..3
    private val fadeHandler = Handler(Looper.getMainLooper())
    // for use with stopServiceRunnable
    private val stopServiceHandler = Handler(Looper.getMainLooper())

    /**
     * DO NOT USE THIS
     */
    private var activityIsStopped = false

    private var activityIsForeground = true
    private var didResumeBackgroundPlayback = false
    private var userIsOperatingSeekbar = false
    private var userIsOperatingTimeline = false
    private val timelineGestureLock = TimelineGestureLock()
    private var timelineController: TimelineController? = null

    private var toast: Toast? = null

    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequestCompat? = null
    private var audioFocusRestore: () -> Unit = {}

    private val psc = Utils.PlaybackStateCache()
    private var mediaSession: MediaSessionCompat? = null

    // 当前播放路径，用于写入最近播放（V1-UI-1 Task 12）
    @Volatile
    private var currentFilepath: String? = null
    private val activePlaybackOwnerId = nextActivePlaybackOwnerId.incrementAndGet()

    // V1.6 字幕/音轨偏好持久化
    private lateinit var trackPrefStore: TrackPreferenceStore
    private lateinit var trackPrefApplier: TrackPreferenceApplier
    private lateinit var externalSubtitleMatcher: ExternalSubtitleMatcher
    @Volatile
    private var trackPrefScanJob: Job? = null
    private var lastTrackPrefGranularity: String = "file"
    private val trackPrefSession = TrackPreferenceSessionGate()
    private val pendingSubtitleAdd = PendingTrackPreferenceAdd()
    private val pendingAudioAdd = PendingTrackPreferenceAdd()

    // V2-INTERACT-1 切片 A：长按倍速
    // 长按进入倍速前的原速，松手恢复
    private var savedPlaybackSpeed: Double = 1.0
    // 长按倍速目标速度（从 prefs 读取，默认 2.0）
    private var longPressSpeedTarget: Double = 2.0
    // 长按检查调度器：500ms 后回调 gestures.checkLongPress()
    private val longPressHandler = Handler(Looper.getMainLooper())
    private val longPressRunnable = Runnable { gestures.checkLongPress() }

    private lateinit var binding: PlayerBinding
    private lateinit var gestures: TouchGestures
    private val seekController = SeekController(SEEK_BAR_PRECISION)
    private var rememberedAspectMode = AspectOptions.Mode.AUTO
    private var speedPanel: SpeedPanelController? = null
    private var playerMenu: PlayerMenuPopup? = null
    private var decodeModePanel: DecodeModePanel? = null
    private var diagnosticsHud: DiagnosticsHudController? = null
    private var mediaInfoPanel: MediaInfoPanel? = null

    // convenience alias
    private val player get() = binding.player

    private val seekBarChangeListener = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
            if (!fromUser)
                return
            if (userIsOperatingTimeline) return
            val dur = psc.durationSec.toDouble()
            val ui = seekController.onProgress(progress, dur)
            binding.seekBubble.visibility = View.VISIBLE
            binding.seekBubble.text = ui.bubbleText
        }

        override fun onStartTrackingTouch(seekBar: SeekBar) {
            if (userIsOperatingTimeline || !timelineGestureLock.allowsSeekBar()) {
                return
            }
            timelineGestureLock.tryAcquire(GestureLockOwner.SEEKBAR)
            userIsOperatingSeekbar = true
            // C-I3：同步当前 progress，避免松手提交上一次拖动目标
            val ui = seekController.onStart(seekBar.progress, psc.durationSec.toDouble())
            binding.seekBubble.visibility = View.VISIBLE
            binding.seekBubble.text = ui.bubbleText
            showControls()
        }

        override fun onStopTrackingTouch(seekBar: SeekBar) {
            val t = if (userIsOperatingSeekbar) seekController.onStop() else null
            if (t != null && !userIsOperatingTimeline) {
                // 与时间线 Scrub 共用 Gate，避免松手后与 MainGrab 并发打主实例
                `is`.xyz.mpv.timeline.MpvCommandGate.execute {
                    try {
                        MPVLib.command(arrayOf("seek", "$t", "absolute+exact"))
                    } catch (_: Throwable) { /* SeekBar 降级 */ }
                }
            }
            binding.seekBubble.visibility = View.GONE
            userIsOperatingSeekbar = false
            timelineGestureLock.release(GestureLockOwner.SEEKBAR)
            showControls()
        }
    }

    private var becomingNoisyReceiverRegistered = false
    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS, "noisy")
            }
        }
    }

    // Fade out controls
    private val fadeRunnable = object : Runnable {
        var hasStarted = false
        private val listener = object : AnimatorListenerAdapter() {
            override fun onAnimationStart(animation: Animator) { hasStarted = true }

            override fun onAnimationCancel(animation: Animator) { hasStarted = false }

            override fun onAnimationEnd(animation: Animator) {
                if (hasStarted)
                    hideControls()
                hasStarted = false
            }
        }

        override fun run() {
            binding.topBar.animate().alpha(0f).setDuration(CONTROLS_FADE_DURATION)
            binding.bottomControls.animate().alpha(0f).setDuration(CONTROLS_FADE_DURATION).setListener(listener)
        }
    }

    // Fade out unlock button
    private val fadeRunnable2 = object : Runnable {
        private val listener = object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                binding.unlockBtn.visibility = View.GONE
            }
        }

        override fun run() {
            binding.unlockBtn.animate().alpha(0f).setDuration(CONTROLS_FADE_DURATION).setListener(listener)
        }
    }

    // Fade out gesture text
    private val fadeRunnable3 = object : Runnable {
        // okay this doesn't actually fade...
        override fun run() {
            binding.gestureTextView.visibility = View.GONE
        }
    }

    private val stopServiceRunnable = Runnable {
        val intent = Intent(this, BackgroundPlaybackService::class.java)
        applicationContext.stopService(intent)
    }

    /* Settings */
    private var statsFPS = false
    private var statsLuaMode = 0 // ==0 disabled, >0 page number

    private var backgroundPlayMode = ""
    private var noUIPauseMode = ""

    private var shouldSavePosition = false

    private var autoRotationMode = ""

    private var controlsAtBottom = true
    private var showMediaTitle = false
    private var useTimeRemaining = false

    private var ignoreAudioFocus = false
    private var playlistExitWarning = true
    private var newIntentReplace = false

    private var smoothSeekGesture = false
    /* * */

    @SuppressLint("ClickableViewAccessibility")
    private fun initListeners() {
        with (binding) {
            prevBtn.setOnClickListener { playlistPrev() }
            nextBtn.setOnClickListener { playlistNext() }
            playBtn.setOnClickListener { player.cyclePause() }
            backBtn.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
            speedChip.setOnClickListener { openSpeedPanel() }
            playlistBtn.setOnClickListener { openPlaylistMenu(pauseForDialog()) }
            overflowBtn.setOnClickListener { openPlayerOverflowMenu() }
            unlockBtn.setOnClickListener { unlockUI() }

            prevBtn.setOnLongClickListener { openPlaylistMenu(pauseForDialog()); true }
            nextBtn.setOnLongClickListener { openPlaylistMenu(pauseForDialog()); true }

            playbackSeekbar.setOnSeekBarChangeListener(seekBarChangeListener)
        }

        player.setOnTouchListener { _, e ->
            if (lockedUI) return@setOnTouchListener false
            if (userIsOperatingTimeline || !timelineGestureLock.allowsVideoGestures()) {
                return@setOnTouchListener false
            }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> timelineGestureLock.tryAcquire(GestureLockOwner.VIDEO)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    timelineGestureLock.release(GestureLockOwner.VIDEO)
            }
            gestures.onTouchEvent(e)
        }

        setupTimeline()

        ViewCompat.setOnApplyWindowInsetsListener(binding.outside) { v, windowInsets ->
            // guidance: https://medium.com/androiddevelopers/gesture-navigation-handling-visual-overlaps-4aed565c134c
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.updateLayoutParams<MarginLayoutParams> {
                // avoid system bars and cutout
                leftMargin = insets.left
                topMargin = insets.top
                bottomMargin = insets.bottom
                rightMargin = insets.right
            }
            WindowInsetsCompat.CONSUMED
        }

        onBackPressedDispatcher.addCallback(this) {
            onBackPressedImpl()
        }

        addOnPictureInPictureModeChangedListener { info ->
            onPiPModeChangedImpl(info.isInPictureInPictureMode)
        }
    }

    private var playbackHasStarted = false
    private var onloadCommands = mutableListOf<Array<String>>()

    // Activity lifetime

    override fun onCreate(icicle: Bundle?) {
        super.onCreate(icicle)

        // Do these here and not in MainActivity because mpv can be launched from a file browser
        Utils.copyAssets(this)
        BackgroundPlaybackService.createNotificationChannel(this)

        binding = PlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Init controls to be hidden and view fullscreen
        hideControls()

        // Initialize listeners for the player view
        initListeners()

        gestures = TouchGestures(this)

        // set up initial UI state
        readSettings()
        onConfigurationChanged(resources.configuration)
        run {
            // edge-to-edge & immersive mode
            WindowCompat.setDecorFitsSystemWindows(window, false)
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        // PiP/Lock 不挤占 V3.5 顶栏；能力仍可从旧 Advanced 路径访问（非本切片验收）
        updateOrientation(true)

        // Parse the intent
        val filepath = parsePathFromIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) {
            parseIntentExtras(intent.extras)
        }

        if (filepath == null) {
            Log.e(TAG, "No file given, exiting")
            showToast(getString(R.string.error_no_file))
            finishWithResult(RESULT_CANCELED)
            return
        }

        // 偏好状态机必须先于 playFile 初始化，避免 START_FILE 抢先到达。
        initTrackPreference()
        player.addObserver(this)
        player.initialize(filesDir.path, cacheDir.path)
        currentFilepath = filepath
        MPVLib.smbSetActivePlayPath(activePlaybackOwnerId, filepath)
        timelineController?.setPlaybackUri(filepath)
        player.playFile(filepath)

        mediaSession = initMediaSession()
        updateMediaSession()
        with (BackgroundPlaybackService) {
            mediaToken = mediaSession?.sessionToken
            thumbnailChanged = {
                updateMediaSession()
            }
        }

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val audioSessionId = audioManager!!.generateAudioSessionId()
        if (audioSessionId != AudioManager.ERROR)
            player.setAudioSessionId(audioSessionId)
        else
            Log.w(TAG, "AudioManager.generateAudioSessionId() returned error")

        volumeControlStream = STREAM_TYPE
    }

    private fun finishWithResult(code: Int, includeTimePos: Boolean = false) {
        // Refer to http://mpv-android.github.io/mpv-android/intent.html
        // FIXME: should track end-file events to accurately report OK vs CANCELED
        if (isFinishing) // only count first call
            return
        val result = Intent(RESULT_INTENT)
        result.data = if (intent.data?.scheme == "file") null else intent.data
        if (includeTimePos) {
            result.putExtra("position", psc.position.toInt())
            result.putExtra("duration", psc.duration.toInt())
        }
        setResult(code, result)
        finish()
    }

    override fun onDestroy() {
        Log.v(TAG, "Exiting.")

        // Suppress any further callbacks
        activityIsForeground = false
        trackPrefSession.destroy()
        eventUiHandler.removeCallbacksAndMessages(null)
        timelineController?.releaseAndWait()
        timelineController = null
        // H2-1 修复：双保险，onDestroy 也清理长按倍速调度
        longPressHandler.removeCallbacks(longPressRunnable)
        // V1.6 取消未完成的外挂字幕扫描
        trackPrefScanJob?.cancel()
        trackPrefScanJob = null
        MPVLib.smbSetActivePlayPath(activePlaybackOwnerId, null)

        if (becomingNoisyReceiverRegistered) {
            unregisterReceiver(becomingNoisyReceiver)
            becomingNoisyReceiverRegistered = false
        }

        with (BackgroundPlaybackService) {
            mediaToken = null
            thumbnailChanged = null
        }
        mediaSession?.let {
            it.isActive = false
            it.release()
        }
        mediaSession = null

        audioFocusRequest?.let {
            AudioManagerCompat.abandonAudioFocusRequest(audioManager!!, it)
        }
        audioFocusRequest = null

        // take the background service with us
        stopServiceRunnable.run()

        player.removeObserver(this)
        player.destroy()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent?) {
        Log.v(TAG, "onNewIntent($intent)")
        super.onNewIntent(intent)

        // Happens when mpv is still running (not necessarily playing) and the user selects a new
        // file to be played from another app
        val filepath = intent?.let { parsePathFromIntent(it) }
        if (filepath == null) {
            return
        }
        if (!activityIsForeground && didResumeBackgroundPlayback) {
            if (this.newIntentReplace) {
                MPVLib.command(arrayOf("loadfile", filepath, "replace"))
                showToast(getString(R.string.notice_file_play))
            } else {
                MPVLib.command(arrayOf("loadfile", filepath, "append"))
                showToast(getString(R.string.notice_file_appended))
            }
            moveTaskToBack(true)
        } else {
            MPVLib.command(arrayOf("loadfile", filepath))
        }
    }

    private fun updateAudioPresence() {
        val haveAudio = MPVLib.getPropertyBoolean("current-tracks/audio/selected")
        if (haveAudio == null) {
            // If we *don't know* if there's an active audio track then don't update to avoid
            // spurious UI changes. The property will become available again later.
            return
        }
        isPlayingAudio = (haveAudio && MPVLib.getPropertyBoolean("mute") != true)
    }

    private fun isPlayingAudioOnly(): Boolean {
        if (!isPlayingAudio)
            return false
        val image = MPVLib.getPropertyString("current-tracks/video/image")
        return image.isNullOrEmpty() || image == "yes"
    }

    private fun shouldBackground(): Boolean {
        if (isFinishing) // about to exit?
            return false
        return when (backgroundPlayMode) {
            "always" -> true
            "audio-only" -> isPlayingAudioOnly()
            else -> false // "never"
        }
    }

    override fun onPause() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (isInMultiWindowMode || isInPictureInPictureMode) {
                Log.v(TAG, "Going into multi-window mode")
                super.onPause()
                return
            }
        }

        onPauseImpl()
    }

    private fun tryStartForegroundService(intent: Intent): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                ContextCompat.startForegroundService(this, intent)
            } catch (e: ForegroundServiceStartNotAllowedException) {
                Log.w(TAG, e)
                return false
            }
        } else {
            ContextCompat.startForegroundService(this, intent)
        }
        return true
    }

    private fun onPauseImpl() {
        val shouldBackground = shouldBackground()
        if (shouldBackground)
            BackgroundPlaybackService.grabThumbnail()
        else
            BackgroundPlaybackService.thumbnail = null
        // media session uses the same thumbnail
        updateMediaSession()

        activityIsForeground = false
        eventUiHandler.removeCallbacksAndMessages(null)
        // H2-1 修复：清理长按倍速调度，避免退后台后 500ms 内仍触发 onPropertyChange(LongPressSpeed)
        longPressHandler.removeCallbacks(longPressRunnable)
        if (isFinishing) {
            savePosition()
            saveRecent()
            // tell mpv to shut down so that any other property changes or such are ignored,
            // preventing useless busywork
            MPVLib.command(arrayOf("stop"))
        } else if (!shouldBackground) {
            player.paused = true
        }
        writeSettings()
        super.onPause()

        didResumeBackgroundPlayback = shouldBackground
        if (shouldBackground) {
            Log.v(TAG, "Resuming playback in background")
            stopServiceHandler.removeCallbacks(stopServiceRunnable)
            val serviceIntent = Intent(this, BackgroundPlaybackService::class.java)
            if (!tryStartForegroundService(serviceIntent)) {
                didResumeBackgroundPlayback = false
                player.paused = true
            }
        }
    }

    private fun readSettings() {
        // FIXME: settings should be in their own class completely
        val prefs = getDefaultSharedPreferences(applicationContext)
        val getString: (String, Int) -> String = { key, defaultRes ->
            prefs.getString(key, resources.getString(defaultRes))!!
        }

        gestures.syncSettings(prefs, resources)

        val statsMode = prefs.getString("stats_mode", "") ?: ""
        this.statsFPS = statsMode == "native_fps"
        this.statsLuaMode = if (statsMode.startsWith("lua"))
            statsMode.removePrefix("lua").toInt()
        else
            0
        this.backgroundPlayMode = getString("background_play", R.string.pref_background_play_default)
        this.noUIPauseMode = getString("no_ui_pause", R.string.pref_no_ui_pause_default)
        this.shouldSavePosition = prefs.getBoolean("save_position", false)
        if (this.autoRotationMode != "manual") // don't reset
            this.autoRotationMode = getString("auto_rotation", R.string.pref_auto_rotation_default)
        this.controlsAtBottom = prefs.getBoolean("bottom_controls", true)
        this.showMediaTitle = prefs.getBoolean("display_media_title", false)
        this.useTimeRemaining = prefs.getBoolean("use_time_remaining", false)
        this.ignoreAudioFocus = prefs.getBoolean("ignore_audio_focus", false)
        this.playlistExitWarning = prefs.getBoolean("playlist_exit_warning", true)
        this.newIntentReplace = prefs.getBoolean("new_intent_replace", false)
        this.smoothSeekGesture = prefs.getBoolean("seek_gesture_smooth", false)
        // V2-INTERACT-1 切片 A：长按倍速目标速度（默认 2.0）
        this.longPressSpeedTarget = prefs.getString("long_press_speed", getString(R.string.pref_long_press_speed_default))
            ?.toDoubleOrNull() ?: 2.0

        // V1.6 偏好粒度变化时重建 store
        val granularity = prefs.getString("track_preference_granularity", "file") ?: "file"
        if (granularity != lastTrackPrefGranularity) {
            lastTrackPrefGranularity = granularity
            trackPrefStore = TrackPreferenceStore(prefs, granularity)
            trackPrefApplier = TrackPreferenceApplier(trackPrefStore, MpvTrackPrefController())
            currentFilepath?.let { uri ->
                startTrackPreferenceSession(
                    uri,
                    trackPrefSession.currentGeneration()
                )
                player.loadTracks()
                applyTrackPreferences()
            }
        }
    }

    /** V1.6 字幕/音轨偏好 + 外挂字幕扫描初始化。 */
    private fun initTrackPreference() {
        val prefs = getDefaultSharedPreferences(applicationContext)
        val granularity = prefs.getString("track_preference_granularity", "file") ?: "file"
        lastTrackPrefGranularity = granularity
        trackPrefStore = TrackPreferenceStore(prefs, granularity)
        trackPrefApplier = TrackPreferenceApplier(trackPrefStore, MpvTrackPrefController())
        // SMB 注入：复用 FileBrowserFragment 的构造方式
        val smbRepo = SmbRepository(ManualSmbRootDao(applicationContext), KeystoreCrypto)
        externalSubtitleMatcher = ExternalSubtitleMatcher(smbRepo)
    }

    /** V1.6 偏好应用的 mpv 控制器实现。 */
    private inner class MpvTrackPrefController : TrackPreferenceApplier.MpvController {
        override fun setSid(sid: Int) {
            if (sid == -1) {
                MPVLib.setPropertyString("sid", "no")
            } else {
                MPVLib.setPropertyInt("sid", sid)
            }
        }
        override fun setAid(aid: Int) {
            if (aid == -1) {
                MPVLib.setPropertyString("aid", "no")
            } else {
                MPVLib.setPropertyInt("aid", aid)
            }
        }
    }

    /** V1.6 记录用户字幕选择；目录/全局粒度不保存临时轨道 ID。 */
    private fun recordSubPreference(sid: Int) {
        val uri = currentFilepath ?: return
        val track = trackIdentity("sub", sid)
        val pref = TrackPreferenceSelection.forSubtitle(
            trackPrefStore.granularityExposed(),
            track
        )
        trackPrefStore.saveSubtitleForFile(uri, pref)
        trackPrefApplier.onUserSubtitleSelected()
    }

    /** V1.6 记录用户音轨选择；目录/全局粒度不保存临时轨道 ID。 */
    private fun recordAudioPreference(aid: Int) {
        val uri = currentFilepath ?: return
        val track = trackIdentity("audio", aid)
        val pref = TrackPreferenceSelection.forAudio(
            trackPrefStore.granularityExposed(),
            track
        )
        trackPrefStore.saveAudioForFile(uri, pref)
        trackPrefApplier.onUserAudioSelected()
    }

    private fun trackIdentity(type: String, id: Int): TrackIdentity {
        val track = player.tracks[type]?.firstOrNull { it.mpvId == id }
        return TrackIdentity(
            id = id,
            lang = track?.lang,
            externalFilename = track?.externalFilename
        )
    }

    private fun trackIdentities(type: String): List<TrackIdentity> =
        player.tracks[type].orEmpty().map {
            TrackIdentity(it.mpvId, it.lang, it.externalFilename)
        }

    private fun startTrackPreferenceSession(uri: String, generation: Long) {
        if (!trackPrefSession.isCurrent(generation)) return
        val prefs = getDefaultSharedPreferences(applicationContext)
        val subPreset = prefs.getString(
            "default_subtitle_lang_preset",
            "chi,zh,chs,cht"
        ) ?: "chi,zh,chs,cht"
        val audioPreset = prefs.getString(
            "default_audio_lang_preset",
            "chi,zh,chs,cht"
        ) ?: "chi,zh,chs,cht"
        val externalSubtitleAutoMatch = prefs.getBoolean(
            "external_subtitle_auto_match",
            true
        )
        trackPrefApplier.onStartFile(uri, subPreset, audioPreset)
        loadPreferredExternalTracks(uri, generation, externalSubtitleAutoMatch)
        scanAndAddExternalSubtitles(uri, generation)
    }

    private fun applyTrackPreferences() {
        trackPrefApplier.onTrackListReady(
            trackIdentities("sub"),
            trackIdentities("audio")
        )
    }

    private fun consumePendingTrackAdditions(generation: Long) {
        pendingSubtitleAdd.consume(generation, trackIdentities("sub"))?.let {
            recordSubPreference(it.id)
        }
        pendingAudioAdd.consume(generation, trackIdentities("audio"))?.let {
            recordAudioPreference(it.id)
        }
    }

    private fun loadPreferredExternalTracks(
        uri: String,
        generation: Long,
        externalSubtitleAutoMatch: Boolean
    ) {
        if (!trackPrefSession.isCurrent(generation)) return
        val pref = trackPrefStore.get(uri)
        if (externalSubtitleAutoMatch) {
            pref.subExternalFilename?.let {
                try {
                    // cached 会复用 Intent/mpv 已加载的同名轨道，避免重复添加。
                    MPVLib.command(arrayOf("sub-add", it, "cached"))
                } catch (e: Exception) {
                    Log.w(TAG, "preferred sub-add failed: ${e.message}")
                }
            }
        }
        pref.audioExternalFilename?.let {
            try {
                MPVLib.command(arrayOf("audio-add", it, "cached"))
            } catch (e: Exception) {
                Log.w(TAG, "preferred audio-add failed: ${e.message}")
            }
        }
    }

    /** V1.6 扫描同目录外挂字幕并 sub-add(auto)。仅当设置开关开启时执行。 */
    private fun scanAndAddExternalSubtitles(uri: String, generation: Long) {
        trackPrefScanJob?.cancel()
        val prefs = getDefaultSharedPreferences(applicationContext)
        val enabled = prefs.getBoolean("external_subtitle_auto_match", true)
        if (!enabled) {
            finishExternalSubtitleLookup(generation)
            return
        }
        trackPrefScanJob = lifecycleScope.launch {
            try {
                val candidates = externalSubtitleMatcher.findCandidates(uri)
                if (!trackPrefSession.isCurrent(generation) || currentFilepath != uri) {
                    return@launch
                }
                if (candidates.isEmpty()) {
                    finishExternalSubtitleLookup(generation)
                    return@launch
                }
                val loaded = getLoadedExternalSubs()
                val toAdd = ExternalSubtitleMatcher.dedupe(candidates, loaded)
                for (subUri in toAdd) {
                    if (!trackPrefSession.isCurrent(generation) || currentFilepath != uri) {
                        return@launch
                    }
                    try {
                        MPVLib.command(
                            ExternalSubtitleMatcher.buildSubAddCommand(uri, subUri)
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "sub-add failed for $subUri: ${e.message}")
                    }
                }
                if (toAdd.isNotEmpty()) delay(EXTERNAL_TRACK_SETTLE_MS)
                finishExternalSubtitleLookup(generation)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "External subtitle scan failed: ${e.message}")
                finishExternalSubtitleLookup(generation)
            }
        }
    }

    private fun finishExternalSubtitleLookup(generation: Long) {
        if (!trackPrefSession.isCurrent(generation)) return
        trackPrefApplier.onExternalSubtitleLookupFinished()
        player.loadTracks()
        consumePendingTrackAdditions(generation)
        applyTrackPreferences()
    }

    private fun addExternalTrack(command: String, path: String) {
        val generation = trackPrefSession.currentGeneration()
        if (!trackPrefSession.isCurrent(generation)) return
        val pending = if (command == "sub-add") {
            trackPrefApplier.onUserSubtitleSelected()
            pendingSubtitleAdd
        } else {
            trackPrefApplier.onUserAudioSelected()
            pendingAudioAdd
        }
        pending.begin(generation, path)
        try {
            MPVLib.command(arrayOf(command, path, "cached"))
        } catch (e: Exception) {
            pending.clear()
            throw e
        }
        // JNI command 当前不暴露 mpv 返回码；成功会先被 track-list consume，
        // 普通命令失败则由超时清理，且不会误清理后发起的其他添加。
        lifecycleScope.launch {
            delay(PENDING_TRACK_ADD_TIMEOUT_MS)
            pending.expire(generation, path)
        }
    }

    /**
     * V1.6 读取 mpv track-list 中已加载的外挂字幕 external-filename 集合。
     * 必须在主线程调用（MPVLib 属性读取非线程安全）。
     */
    private fun getLoadedExternalSubs(): Set<String> {
        val result = mutableSetOf<String>()
        val count = try { MPVLib.getPropertyInt("track-list/count") ?: 0 } catch (_: Exception) { 0 }
        for (i in 0 until count) {
            val type = try { MPVLib.getPropertyString("track-list/$i/type") } catch (_: Exception) { null } ?: continue
            if (type != "sub") continue
            val external = try { MPVLib.getPropertyBoolean("track-list/$i/external") } catch (_: Exception) { false } ?: false
            if (!external) continue
            val filename = try { MPVLib.getPropertyString("track-list/$i/external-filename") } catch (_: Exception) { null } ?: continue
            result.add(filename)
        }
        return result
    }

    private fun writeSettings() {
        val prefs = getDefaultSharedPreferences(applicationContext)

        with (prefs.edit()) {
            putBoolean("use_time_remaining", useTimeRemaining)
            commit()
        }
    }

    override fun onStart() {
        super.onStart()
        activityIsStopped = false
    }

    override fun onStop() {
        super.onStop()
        activityIsStopped = true
    }

    override fun onResume() {
        // If we weren't actually in the background (e.g. multi window mode), don't reinitialize stuff
        if (activityIsForeground) {
            super.onResume()
            return
        }

        if (lockedUI) { // precaution
            Log.w(TAG, "resumed with locked UI, unlocking")
            unlockUI()
        }

        // Init controls to be hidden and view fullscreen
        hideControls()
        readSettings()

        activityIsForeground = true
        // stop background service with a delay
        stopServiceHandler.removeCallbacks(stopServiceRunnable)
        stopServiceHandler.postDelayed(stopServiceRunnable, 1000L)

        refreshUi()

        super.onResume()
    }

    private fun savePosition() {
        if (!shouldSavePosition)
            return
        if (MPVLib.getPropertyBoolean("eof-reached") ?: true) {
            Log.d(TAG, "player indicates EOF, not saving watch-later config")
            return
        }
        MPVLib.command(arrayOf("write-watch-later-config"))
    }

    // 写入最近播放记录（V1-UI-1 Task 12）
    // 仅记录 nassmb:// / content:// / file:// 等可重建 URI，filepath 字符串直接作为 URI
    private fun saveRecent() {
        val path = currentFilepath ?: return
        // 跳过无法重建的纯路径
        if (!path.startsWith("nassmb://") && !path.startsWith("content://") && !path.startsWith("file://"))
            return
        val pos = psc.position.coerceAtLeast(0L)
        val dur = psc.duration.coerceAtLeast(0L)
        val title = path.substringAfterLast('/').ifEmpty { path }
        val entity = `is`.xyz.mpv.data.entity.RecentEntity(
            uri = path,
            title = title,
            position = pos,
            duration = dur,
            lastPlayed = System.currentTimeMillis()
        )
        kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                `is`.xyz.mpv.data.dao.ManualRecentDao(this@MPVActivity).insert(entity)
            } catch (e: Exception) {
                Log.w(TAG, "saveRecent failed: ${e.message}")
            }
        }
    }

    /**
     * Requests or abandons audio focus and noisy receiver depending on the playback state.
     * @warning Call from event thread, not UI thread
     */
    private fun handleAudioFocus() {
        if ((psc.pause && !psc.cachePause) || !isPlayingAudio) {
            if (becomingNoisyReceiverRegistered)
                unregisterReceiver(becomingNoisyReceiver)
            becomingNoisyReceiverRegistered = false
            // TODO: could abandon audio focus after a timeout
        } else {
            if (!becomingNoisyReceiverRegistered)
                registerReceiver(
                    becomingNoisyReceiver,
                    IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
                )
            becomingNoisyReceiverRegistered = true
            // (re-)request audio focus
            // Note that this will actually request focus every time the user unpauses, refer to discussion in #1066
            if (requestAudioFocus()) {
                onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN, "request")
            } else {
                onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS, "request")
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        val manager = audioManager ?: return false
        val req = audioFocusRequest ?:
            with(AudioFocusRequestCompat.Builder(AudioManagerCompat.AUDIOFOCUS_GAIN)) {
            setAudioAttributes(with(AudioAttributesCompat.Builder()) {
                // N.B.: libmpv may use different values in ao_audiotrack, but here we always pretend to be music.
                setUsage(AudioAttributesCompat.USAGE_MEDIA)
                setContentType(AudioAttributesCompat.CONTENT_TYPE_MUSIC)
                build()
            })
            setOnAudioFocusChangeListener {
                onAudioFocusChange(it, "callback")
            }
            build()
        }
        val res = AudioManagerCompat.requestAudioFocus(manager, req)
        if (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            audioFocusRequest = req
            return true
        }
        return false
    }

    // This handles both "real" audio focus changes by the callbacks, which aren't
    // really used anymore after Android 12 (except for AUDIOFOCUS_LOSS),
    // as well as actions equivalent to a focus change that we make up ourselves.
    private fun onAudioFocusChange(type: Int, source: String) {
        Log.v(TAG, "Audio focus changed: $type ($source)")
        if (ignoreAudioFocus || isFinishing)
            return
        when (type) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                // loss can occur in addition to ducking, so remember the old callback
                val oldRestore = audioFocusRestore
                val wasPlayerPaused = player.paused ?: false
                player.paused = true
                audioFocusRestore = {
                    oldRestore()
                    if (!wasPlayerPaused) player.paused = false
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                MPVLib.command(arrayOf("multiply", "volume", AUDIO_FOCUS_DUCKING.toString()))
                audioFocusRestore = {
                    val inv = 1f / AUDIO_FOCUS_DUCKING
                    MPVLib.command(arrayOf("multiply", "volume", inv.toString()))
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                audioFocusRestore()
                audioFocusRestore = {}
            }
        }
    }

    // UI

    /** dpad navigation */
    private var btnSelected = -1

    private var mightWantToToggleControls = false

    /** true if we're actually outputting any audio (includes the mute state, but not pausing) */
    private var isPlayingAudio = false

    private var useAudioUI = false

    private var lockedUI = false

    private fun pauseForDialog(): StateRestoreCallback {
        val useKeepOpen = when (noUIPauseMode) {
            "always" -> true
            "audio-only" -> isPlayingAudioOnly()
            else -> false // "never"
        }
        if (useKeepOpen) {
            // don't pause but set keep-open so mpv doesn't exit while the user is doing stuff
            val oldValue = MPVLib.getPropertyString("keep-open")
            MPVLib.setPropertyBoolean("keep-open", true)
            return {
                oldValue?.also { MPVLib.setPropertyString("keep-open", it) }
            }
        }

        // Pause playback during UI dialogs
        val wasPlayerPaused = player.paused ?: true
        player.paused = true
        return {
            if (!wasPlayerPaused)
                player.paused = false
        }
    }

    private fun updateStats() {
        if (!statsFPS)
            return
        binding.statsTextView.text = getString(R.string.ui_fps, player.estimatedVfFps)
    }

    private fun controlsShouldBeVisible(): Boolean {
        if (lockedUI)
            return false
        return useAudioUI || btnSelected != -1 || userIsOperatingSeekbar
    }

    /** Make controls visible, also controls the timeout until they fade. */
    private fun showControls() {
        if (lockedUI) {
            Log.w(TAG, "cannot show UI in locked mode")
            return
        }

        // remove all callbacks that were to be run for fading
        fadeHandler.removeCallbacks(fadeRunnable)
        binding.bottomControls.animate().cancel()
        binding.topBar.animate().cancel()

        // reset controls alpha to be visible
        binding.bottomControls.alpha = 1f
        binding.topBar.alpha = 1f

        if (binding.bottomControls.visibility != View.VISIBLE) {
            binding.bottomControls.visibility = View.VISIBLE
            binding.topBar.visibility = View.VISIBLE

            if (this.statsFPS) {
                updateStats()
                binding.statsTextView.visibility = View.VISIBLE
            }

            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            insetsController.show(WindowInsetsCompat.Type.navigationBars())
        }

        // add a new callback to hide the controls once again
        if (!controlsShouldBeVisible())
            fadeHandler.postDelayed(fadeRunnable, CONTROLS_DISPLAY_TIMEOUT)
    }

    /** Hide controls instantly */
    fun hideControls() {
        if (controlsShouldBeVisible())
            return
        // use GONE here instead of INVISIBLE (which makes more sense) because of Android bug with surface views
        // see http://stackoverflow.com/a/12655713/2606891
        binding.bottomControls.visibility = View.GONE
        binding.topBar.visibility = View.GONE
        binding.statsTextView.visibility = View.GONE

        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
    }

    /** Start fading out the controls */
    private fun hideControlsFade() {
        fadeHandler.removeCallbacks(fadeRunnable)
        fadeHandler.post(fadeRunnable)
    }

    /**
     * Toggle visibility of controls (if allowed)
     * @return future visibility state
     */
    private fun toggleControls(): Boolean {
        if (lockedUI)
            return false
        if (controlsShouldBeVisible())
            return true
        return if (binding.bottomControls.visibility == View.VISIBLE && !fadeRunnable.hasStarted) {
            hideControlsFade()
            false
        } else {
            showControls()
            true
        }
    }

    private fun showUnlockControls() {
        fadeHandler.removeCallbacks(fadeRunnable2)
        binding.unlockBtn.animate().setListener(null).cancel()

        binding.unlockBtn.alpha = 1f
        binding.unlockBtn.visibility = View.VISIBLE

        fadeHandler.postDelayed(fadeRunnable2, CONTROLS_DISPLAY_TIMEOUT)
    }

    override fun dispatchKeyEvent(ev: KeyEvent): Boolean {
        if (lockedUI) {
            showUnlockControls()
            return super.dispatchKeyEvent(ev)
        }

        // try built-in event handler first, forward all other events to libmpv
        val handled = interceptDpad(ev) ||
                (ev.action == KeyEvent.ACTION_DOWN && interceptKeyDown(ev)) ||
                player.onKey(ev)
        if (handled) {
            return true
        }
        return super.dispatchKeyEvent(ev)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent?): Boolean {
        if (lockedUI)
            return super.dispatchGenericMotionEvent(ev)

        if (ev != null && ev.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) {
            if (player.onPointerEvent(ev))
                return true
            // keep controls visible when mouse moves
            if (ev.actionMasked == MotionEvent.ACTION_HOVER_MOVE)
                showControls()
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (lockedUI) {
            if (ev.action == MotionEvent.ACTION_UP || ev.action == MotionEvent.ACTION_DOWN)
                showUnlockControls()
            return super.dispatchTouchEvent(ev)
        }

        if (super.dispatchTouchEvent(ev)) {
            // reset delay if the event has been handled
            // ideally we'd want to know if the event was delivered to controls, but we can't
            if (binding.bottomControls.visibility == View.VISIBLE && !fadeRunnable.hasStarted)
                showControls()
            if (ev.action == MotionEvent.ACTION_UP)
                return true
        }
        if (ev.action == MotionEvent.ACTION_DOWN)
            mightWantToToggleControls = true
        if (ev.action == MotionEvent.ACTION_UP && mightWantToToggleControls) {
            toggleControls()
        }
        return true
    }

    /**
     * Returns views eligible for dpad button navigation
     */
    private fun dpadButtons(): Sequence<View> {
        val groups = arrayOf(binding.botRow5, binding.topBar)
        return sequence {
            for (g in groups) {
                for (i in 0 until g.childCount) {
                    val view = g.getChildAt(i)
                    if (view.isEnabled && view.isVisible && view.isFocusable)
                        yield(view)
                }
            }
        }
    }

    private fun interceptDpad(ev: KeyEvent): Boolean {
        if (btnSelected == -1) { // UP and DOWN are always grabbed and overridden
            when (ev.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (ev.action == KeyEvent.ACTION_DOWN) { // activate dpad navigation
                        btnSelected = 0
                        updateSelectedDpadButton()
                        showControls()
                    }
                    return true
                }
            }
            return false
        }

        // this runs when dpad navigation is active:
        when (ev.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (ev.action == KeyEvent.ACTION_DOWN) { // deactivate dpad navigation
                    btnSelected = -1
                    updateSelectedDpadButton()
                    hideControlsFade()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (ev.action == KeyEvent.ACTION_DOWN) {
                    btnSelected = (btnSelected + 1) % dpadButtons().count()
                    updateSelectedDpadButton()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (ev.action == KeyEvent.ACTION_DOWN) {
                    val count = dpadButtons().count()
                    btnSelected = (count + btnSelected - 1) % count
                    updateSelectedDpadButton()
                }
                return true
            }
            KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> {
                if (ev.action == KeyEvent.ACTION_UP) {
                    val view = dpadButtons().elementAtOrNull(btnSelected)
                    // 500ms appears to be the standard
                    if (ev.eventTime - ev.downTime > 500L)
                        view?.performLongClick()
                    else
                        view?.performClick()
                }
                return true
            }
        }
        return false
    }

    private fun updateSelectedDpadButton() {
        val colorFocused = ContextCompat.getColor(this, R.color.tint_btn_bg_focused)
        val colorNoFocus = ContextCompat.getColor(this, R.color.tint_btn_bg_nofocus)

        dpadButtons().forEachIndexed { i, child ->
            if (i == btnSelected)
                child.setBackgroundColor(colorFocused)
            else
                child.setBackgroundColor(colorNoFocus)
        }
    }

    private fun interceptKeyDown(event: KeyEvent): Boolean {
        // intercept some keys to provide functionality "native" to
        // mpv-android even if libmpv already implements these
        var unhandled = 0

        when (event.unicodeChar.toChar()) {
            // (overrides a default binding)
            'j' -> cycleSub()
            '#' -> cycleAudio()

            else -> unhandled++
        }
        // Note: dpad center is bound according to how Android TV apps should generally behave,
        // see <https://developer.android.com/docs/quality-guidelines/tv-app-quality>.
        // Due to implementation inconsistencies enter and numpad enter need to perform the same
        // function (issue #963).
        when (event.keyCode) {
            // (no default binding)
            KeyEvent.KEYCODE_CAPTIONS -> cycleSub()
            KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK -> cycleAudio()
            KeyEvent.KEYCODE_INFO -> toggleControls()
                KeyEvent.KEYCODE_MENU -> openPlayerOverflowMenu()
                KeyEvent.KEYCODE_GUIDE -> openPlayerOverflowMenu()
            KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> player.cyclePause()

            // (overrides a default binding)
            KeyEvent.KEYCODE_ENTER -> player.cyclePause()

            else -> unhandled++
        }

        return unhandled < 2
    }

    private fun onBackPressedImpl() {
        if (lockedUI)
            return showUnlockControls()

        if (binding.timelineDetailRoot.isVisible) {
            timelineController?.closeDetail()
            return
        }

        val notYetPlayed = psc.playlistCount - psc.playlistPos - 1
        if (notYetPlayed <= 0 || !playlistExitWarning) {
            finishWithResult(RESULT_OK, true)
            return
        }

        val restore = pauseForDialog()
        with (AlertDialog.Builder(this)) {
            setMessage(getString(R.string.exit_warning_playlist, notYetPlayed))
            setPositiveButton(R.string.dialog_yes) { dialog, _ ->
                dialog.dismiss()
                finishWithResult(RESULT_OK, true)
            }
            setNegativeButton(R.string.dialog_no) { dialog, _ ->
                dialog.dismiss()
                restore()
            }
            create().show()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val isLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = windowManager.currentWindowMetrics
            gestures.setMetrics(wm.bounds.width().toFloat(), wm.bounds.height().toFloat())
        } else @Suppress("DEPRECATION") {
            val dm = DisplayMetrics()
            windowManager.defaultDisplay.getRealMetrics(dm)
            gestures.setMetrics(dm.widthPixels.toFloat(), dm.heightPixels.toFloat())
        }

        // Adjust control margins
        binding.bottomControls.updateLayoutParams<MarginLayoutParams> {
            bottomMargin = if (!controlsAtBottom) {
                Utils.convertDp(this@MPVActivity, 60f)
            } else {
                0
            }
            leftMargin = if (!controlsAtBottom) {
                Utils.convertDp(this@MPVActivity, if (isLandscape) 60f else 24f)
            } else {
                0
            }
            rightMargin = leftMargin
        }
    }

    private fun onPiPModeChangedImpl(state: Boolean) {
        Log.v(TAG, "onPiPModeChanged($state)")
        if (state) {
            lockedUI = true
            hideControls()
            return
        }

        unlockUI()
        // For whatever stupid reason Android provides no good detection for when PiP is exited
        // so we have to do this shit <https://stackoverflow.com/questions/43174507/#answer-56127742>
        // If we don't exit the activity here it will stick around and not be retrievable from the
        // recents screen, or react to onNewIntent().
        if (activityIsStopped) {
            // Note: On Android 12 or older there's another bug with this: the result will not
            // be delivered to the calling activity and is instead instantly returned the next
            // time, which makes it looks like the file picker is broken.
            finishWithResult(RESULT_OK, true)
        }
    }

    private fun playlistPrev() = MPVLib.command(arrayOf("playlist-prev"))
    private fun playlistNext() = MPVLib.command(arrayOf("playlist-next"))

    private fun showToast(msg: String, cancel: Boolean = false) {
        if (cancel)
            toast?.cancel()
        toast = Toast.makeText(this, msg, Toast.LENGTH_SHORT).apply {
            setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, 0)
            show()
        }
    }

    // Intent/Uri parsing

    private fun parsePathFromIntent(intent: Intent): String? {
        fun safeResolveUri(u: Uri?): String? {
            return if (u != null && u.isHierarchical && !u.isRelative)
                resolveUri(u)
            else null
        }

        return when (intent.action) {
            Intent.ACTION_VIEW -> {
                // Normal file open or URL view
                intent.data?.let { resolveUri(it) }
            }

            Intent.ACTION_SEND -> {
                // Handle single shared file or text link
                var parsed = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (parsed == null) {
                    parsed = intent.getStringExtra(Intent.EXTRA_TEXT)?.let {
                        Uri.parse(it.trim())
                    }
                }

                safeResolveUri(parsed)
            }

            Intent.ACTION_SEND_MULTIPLE -> {
                // Multiple shared files
                val uris = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (!uris.isNullOrEmpty()) {
                    val paths = uris.mapNotNull { uri ->
                        safeResolveUri(uri)
                    }
                    if (paths.size == 1) {
                        return paths[0]
                    } else if (!paths.isEmpty()) {
                        // Use a memory playlist
                        val memoryUri = "memory://#EXTM3U\n${paths.joinToString("\n")}\n"
                        Log.v(TAG, "Created memory playlist URI (${paths.size})")
                        return memoryUri
                    }
                }
                return null
            }

            else -> {
                // Custom intent from MainScreenFragment / extras
                val path = intent.getStringExtra("filepath") ?: return null
                if (PathRedactor.containsCredentials(path)) {
                    Log.e(TAG, "rejecting filepath extra with embedded credentials")
                    runOnUiThread {
                        Toast.makeText(
                            this,
                            R.string.open_url_credentials_rejected,
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    null
                } else {
                    path
                }
            }
        }
    }

    private fun resolveUri(data: Uri): String? {
        val asString = data.toString()
        if (PathRedactor.containsCredentials(asString)) {
            Log.e(TAG, "rejecting URI with embedded credentials")
            runOnUiThread {
                Toast.makeText(
                    this,
                    R.string.open_url_credentials_rejected,
                    Toast.LENGTH_LONG
                ).show()
            }
            return null
        }
        val filepath = when (data.scheme) {
            "file" -> data.path
            "content" -> translateContentUri(data)
            // mpv supports data URIs but needs data:// to pass it through correctly
            "data" -> "data://${data.schemeSpecificPart}"
            "http", "https", "rtmp", "rtmps", "rtp", "rtsp", "mms", "mmst", "mmsh",
            "tcp", "udp", "lavf", "ftp", "nassmb"
            -> asString
            else -> null
        }

        if (filepath == null)
            Log.e(TAG, "unknown scheme: ${data.scheme}")
        return filepath
    }

    private fun translateContentUri(uri: Uri): String {
        val resolver = applicationContext.contentResolver
        Log.v(TAG, "Resolving content URI: $uri")
        try {
            resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                // See if we can skip the indirection and read the real file directly
                val path = Utils.findRealPath(pfd.fd)
                if (path != null) {
                    Log.v(TAG, "Found real file path: ${PathRedactor.redact(path)}")
                    return path
                }
            }
        } catch(e: Exception) {
            Log.e(TAG, "Failed to open content fd: $e")
        }

        // Otherwise, just let mpv open the content URI directly via ffmpeg
        return uri.toString()
    }

    private fun parseIntentExtras(extras: Bundle?) {
        onloadCommands.clear()
        if (extras == null)
            return

        fun pushOption(key: String, value: String) {
            onloadCommands.add(arrayOf("set", "file-local-options/${key}", value))
        }

        // Refer to http://mpv-android.github.io/mpv-android/intent.html
        // Note: these only apply to the first file, it's not clear what the semantics for a
        // playlist should be.

        if (extras.getByte("decode_mode") == 2.toByte())
            pushOption("hwdec", "no")
        if (extras.containsKey("subs")) {
            val subList = Utils.getParcelableArray<Uri>(extras, "subs")
            val subsToEnable = Utils.getParcelableArray<Uri>(extras, "subs.enable")

            for (suburi in subList) {
                val subfile = resolveUri(suburi) ?: continue
                val flag = if (subsToEnable.any { it == suburi }) "select" else "auto"

                Log.v(TAG, "Adding subtitles from intent extras: $subfile")
                onloadCommands.add(arrayOf("sub-add", subfile, flag))
            }
        }
        extras.getInt("position", 0).let {
            if (it > 0)
                pushOption("start", "${it / 1000f}")
        }
        extras.getString("title", "").let {
            if (!it.isNullOrEmpty())
                pushOption("force-media-title", it)
        }
        // TODO: `headers` would be good, maybe `tls_verify`
    }

    // UI (Part 2)

    data class TrackData(val trackId: Int, val trackType: String)
    private fun trackSwitchNotification(f: () -> TrackData) {
        val (track_id, track_type) = f()
        val trackPrefix = when (track_type) {
            "audio" -> getString(R.string.track_audio)
            "sub"   -> getString(R.string.track_subs)
            "video" -> getString(R.string.browser_type_video)
            else    -> getString(R.string.browser_err_unknown)
        }

        val msg = if (track_id == -1) {
            "$trackPrefix ${getString(R.string.track_off)}"
        } else {
            val trackName = player.tracks[track_type]?.firstOrNull{ it.mpvId == track_id }?.name ?: "???"
            "$trackPrefix $trackName"
        }
        showToast(msg, true)
    }

    private fun cycleAudio() = trackSwitchNotification {
        player.cycleAudio(); recordAudioPreference(player.aid); TrackData(player.aid, "audio")
    }
    private fun cycleSub() = trackSwitchNotification {
        player.cycleSub(); recordSubPreference(player.sid); TrackData(player.sid, "sub")
    }

    private fun selectTrack(type: String, get: () -> Int, set: (Int) -> Unit) {
        val tracks = player.tracks.getValue(type)
        val selectedMpvId = get()
        val selectedIndex = tracks.indexOfFirst { it.mpvId == selectedMpvId }
        val restore = pauseForDialog()

        with (AlertDialog.Builder(this)) {
            setSingleChoiceItems(tracks.map { it.name }.toTypedArray(), selectedIndex) { dialog, item ->
                val trackId = tracks[item].mpvId

                set(trackId)
                // V1.6 按类型记录单字段偏好，避免污染另一类型
                if (type == "audio") recordAudioPreference(trackId)
                else if (type == "sub") recordSubPreference(trackId)
                dialog.dismiss()
                trackSwitchNotification { TrackData(trackId, type) }
            }
            setOnDismissListener { restore() }
            create().show()
        }
    }

    private fun pickAudio() = selectTrack("audio", { player.aid }, { player.aid = it })

    private fun pickSub() {
        val restore = pauseForDialog()
        val impl = SubTrackDialog(player)
        lateinit var dialog: AlertDialog
        impl.listener = { it, secondary ->
            if (secondary)
                player.secondarySid = it.mpvId
            else {
                player.sid = it.mpvId
                recordSubPreference(it.mpvId)
            }
            dialog.dismiss()
            trackSwitchNotification { TrackData(it.mpvId, SubTrackDialog.TRACK_TYPE) }
        }

        dialog = with (AlertDialog.Builder(this)) {
            val inflater = LayoutInflater.from(context)
            setView(impl.buildView(inflater))
            setOnDismissListener { restore() }
            create()
        }
        dialog.show()
    }

    private fun openPlaylistMenu(restore: StateRestoreCallback) {
        val impl = PlaylistDialog(player)
        lateinit var dialog: AlertDialog

        impl.listeners = object : PlaylistDialog.Listeners {
            private fun openFilePicker(skip: Int) {
                openFilePickerFor(RCODE_LOAD_FILE, "", skip) { result, data ->
                    if (result == RESULT_OK) {
                        val path = data!!.getStringExtra("path")!!
                        MPVLib.command(arrayOf("loadfile", path, "append"))
                        impl.refresh()
                    }
                }
            }
            override fun pickFile() = openFilePicker(FilePickerActivity.FILE_PICKER)

            override fun openUrl() {
                val helper = Utils.OpenUrlDialog(this@MPVActivity)
                with (helper) {
                    builder.setPositiveButton(R.string.dialog_ok) { _, _ ->
                        MPVLib.command(arrayOf("loadfile", helper.text, "append"))
                        impl.refresh()
                    }
                    builder.setNegativeButton(R.string.dialog_cancel) { dialog, _ -> dialog.cancel() }
                    create().show()
                }
            }

            override fun onItemPicked(item: MPVView.PlaylistItem) {
                MPVLib.setPropertyInt("playlist-pos", item.index)
                dialog.dismiss()
            }

            override fun onResumePicked(uri: String) {
                if (PathRedactor.containsCredentials(uri)) {
                    Toast.makeText(
                        this@MPVActivity,
                        R.string.open_url_credentials_rejected,
                        Toast.LENGTH_LONG
                    ).show()
                    return
                }
                MPVLib.command(arrayOf("loadfile", uri, "replace"))
                dialog.dismiss()
            }
        }

        dialog = with (AlertDialog.Builder(this)) {
            val inflater = LayoutInflater.from(context)
            setView(impl.buildView(inflater))
            setOnDismissListener { restore() }
            create()
        }
        dialog.show()
    }

    private fun pickDecoder() {
        val restore = pauseForDialog()

        val items = mutableListOf(
            Pair("HW (mediacodec-copy)", "mediacodec-copy"),
            Pair("SW", "no")
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            items.add(0, Pair("HW+ (mediacodec)", "mediacodec"))
        val hwdecActive = player.hwdecActive
        val selectedIndex = items.indexOfFirst { it.second == hwdecActive }
        with (AlertDialog.Builder(this)) {
            setSingleChoiceItems(items.map { it.first }.toTypedArray(), selectedIndex ) { dialog, idx ->
                MPVLib.setPropertyString("hwdec", items[idx].second)
                dialog.dismiss()
            }
            setOnDismissListener { restore() }
            create().show()
        }
    }

    private fun cycleSpeed() {
        player.cycleSpeed()
    }

    private fun pickSpeed() {
        // TODO: replace this with SliderPickerDialog
        val picker = SpeedPickerDialog()

        val restore = pauseForDialog()
        genericPickerDialog(picker, R.string.title_speed_dialog, "speed") {
            restore()
        }
    }

    private fun goIntoPiP() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N)
            return
        updatePiPParams(true)
        enterPictureInPictureMode()
    }

    private fun lockUI() {
        lockedUI = true
        hideControlsFade()
    }

    private fun unlockUI() {
        binding.unlockBtn.visibility = View.GONE
        lockedUI = false
        showControls()
    }

    data class MenuItem(@IdRes val idRes: Int, val handler: () -> Boolean)
    private fun genericMenu(
            @LayoutRes layoutRes: Int, buttons: List<MenuItem>, hiddenButtons: Set<Int>,
            restoreState: StateRestoreCallback) {
        lateinit var dialog: AlertDialog

        val builder = AlertDialog.Builder(this)
        val dialogView = LayoutInflater.from(builder.context).inflate(layoutRes, null)

        for (button in buttons) {
            val buttonView = dialogView.findViewById<Button>(button.idRes)
            buttonView.setOnClickListener {
                val ret = button.handler()
                if (ret) // restore state immediately
                    restoreState()
                dialog.dismiss()
            }
        }

        hiddenButtons.forEach { dialogView.findViewById<View>(it).isVisible = false }

        if (Utils.visibleChildren(dialogView) == 0) {
            Log.w(TAG, "Not showing menu because it would be empty")
            restoreState()
            return
        }

        Utils.handleInsetsAsPadding(dialogView)

        with (builder) {
            setView(dialogView)
            setOnCancelListener { restoreState() }
            dialog = create()
        }
        dialog.show()
    }


    /** 屏⑭ 调速面板 */
    private fun openSpeedPanel() {
        if (speedPanel == null) {
            speedPanel = SpeedPanelController(this) { speed ->
                player.playbackSpeed = speed
                updateSpeedButton()
                showControls()
            }
        }
        speedPanel!!.show(binding.bottomControls, player.playbackSpeed ?: 1.0)
    }

    /** 屏⑮ 溢出菜单 */
    private fun openPlayerOverflowMenu() {
        if (playerMenu == null) {
            playerMenu = PlayerMenuPopup(this, object : PlayerMenuPopup.Callbacks {
                override fun onAudioTracks() = openAudioTrackPanel()
                override fun onSubtitles() = openSubtitlePanel()
                override fun onAspectRotate() = openAspectRotatePanel()
                override fun onSwitchOrientation() = cycleOrientation()
                override fun onPlaylist() = openPlaylistMenu(pauseForDialog())
                override fun onDecodeMode() = openDecodeModePanel()
                override fun onDiagnostics() = toggleDiagnosticsHud()
                override fun onEnterTimeline() = openTimelineDetail()
                // V2-INTERACT-1 切片 D：收藏当前播放文件
                override fun onFavorite() = addCurrentFavorite()
            })
        }
        playerMenu!!.show(binding.overflowBtn)
    }

    private fun openTimelineDetail() {
        val prefs = getDefaultSharedPreferences(this)
        if (!prefs.getBoolean("timeline_enabled", true)) {
            Toast.makeText(this, R.string.timeline_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        timelineController?.openDetail()
        showControls()
    }

    private fun setupTimeline() {
        val prefs = getDefaultSharedPreferences(this)
        val enabled = prefs.getBoolean("timeline_enabled", true)
        // 拖动预览改走主 Surface seek，不再用 MainGrab 截图遮罩
        val host = object : TimelineController.Host {
            override fun context() = this@MPVActivity
            // live 读空时回退 psc.pause（属性回调缓存），避免 4× 暂停补图被误判为 playing。
            override fun isPaused() = player.paused ?: psc.pause
            override fun setPaused(paused: Boolean) { player.paused = paused }
            override fun isMuted() = MPVLib.getPropertyBoolean("mute") == true
            override fun setMuted(muted: Boolean) {
                MPVLib.setPropertyBoolean("mute", muted)
            }
            override fun playbackSpeed(): Double {
                player.playbackSpeed?.takeIf { it > 0.0 }?.let { return it }
                // 属性回调缓存；防止 double 读空时时间线按 1.0 误调度播放中 Idle。
                return psc.speed.toDouble().coerceAtLeast(0.01)
            }
            override fun setPlaybackSpeed(speed: Double) { player.playbackSpeed = speed }
            override fun durationSec() = psc.durationSec.toDouble().coerceAtLeast(0.1)
            override fun timePosSec() =
                psc.positionFullSec ?: player.timePos ?: psc.positionSec.toDouble()
            override fun setDetailHud(text: String) {
                binding.timelineDetailHud.text = text
            }
            override fun showDetail(show: Boolean) {
                binding.timelineDetailRoot.visibility = if (show) View.VISIBLE else View.GONE
                if (show) {
                    // 详视底部面板打开时隐藏顶栏，避免关闭键与 backBtn 命中重叠
                    binding.topBar.visibility = View.GONE
                    binding.timelineMiniStrip.visibility = View.GONE
                    binding.timelineDetailRoot.bringToFront()
                } else {
                    mightWantToToggleControls = false
                    fadeHandler.removeCallbacks(fadeRunnable)
                    binding.bottomControls.animate().cancel()
                    binding.topBar.animate().cancel()
                    binding.bottomControls.alpha = 1f
                    binding.topBar.alpha = 1f
                    binding.bottomControls.visibility = View.VISIBLE
                    binding.topBar.visibility = View.VISIBLE
                    binding.timelineMiniStrip.visibility = View.VISIBLE
                    binding.timelineMiniStrip.bringToFront()
                    if (!controlsShouldBeVisible()) {
                        fadeHandler.postDelayed(fadeRunnable, CONTROLS_DISPLAY_TIMEOUT)
                    }
                }
            }
            override fun isDetailVisible() =
                binding.timelineDetailRoot.visibility == View.VISIBLE
            override fun miniStrip(): TimelineStripView = binding.timelineMiniStrip
            override fun detailStrip(): TimelineStripView = binding.timelineDetailStrip
            override fun onTimelineSeekCommitted(t: Double) {
                updatePlaybackPos(t.toInt(), updateTimeline = false)
            }
            override fun gestureLock() = timelineGestureLock
            override fun setUserOperatingTimeline(active: Boolean) {
                userIsOperatingTimeline = active
            }
            override fun showPlayerFillFreeze(bitmap: android.graphics.Bitmap?) {
                val iv = binding.playerFillFreeze
                if (bitmap == null) {
                    iv.setImageDrawable(null)
                    iv.visibility = View.GONE
                    return
                }
                iv.setImageBitmap(bitmap)
                iv.visibility = View.VISIBLE
                iv.bringToFront()
            }
            override fun hidePlayerFillFreeze() {
                binding.playerFillFreeze.setImageDrawable(null)
                binding.playerFillFreeze.visibility = View.GONE
            }
        }
        timelineController = TimelineController(
            host = host,
            enabled = enabled,
            filmstripFrameSource = `is`.xyz.mpv.timeline.MpvHeadlessFilmstripFrameSource(this)
        ).also {
            it.setPlaybackUri(currentFilepath)
            it.attachStripListeners()
            it.onDurationOrViewport(psc.durationSec.toDouble().coerceAtLeast(1.0), resources.displayMetrics.widthPixels.toFloat())
            // 勿在此处读 video-params：onCreate 时 libmpv 可能尚未 init。
        }
        binding.timelineDetailClose.setOnClickListener {
            mightWantToToggleControls = false
            timelineController?.closeDetail()
        }
    }

    private fun openDecodeModePanel() {
        if (decodeModePanel == null) {
            decodeModePanel = DecodeModePanel(this) { showControls() }
        }
        decodeModePanel!!.show(binding.bottomControls)
    }

    private fun toggleDiagnosticsHud() {
        if (diagnosticsHud == null) {
            diagnosticsHud = DiagnosticsHudController(this, binding.outside) {
                openMediaInfoPanel()
            }
        }
        diagnosticsHud!!.toggle()
        showControls()
    }

    private fun openMediaInfoPanel() {
        if (mediaInfoPanel == null) {
            mediaInfoPanel = MediaInfoPanel(this)
        }
        mediaInfoPanel!!.show(binding.outside)
    }

    /**
     * @param includeOff false 时过滤 mpvId=-1（字幕面板自带英文 Off，避免与 localized track_off 重复，C-I1）
     */
    private fun trackRows(type: String, includeOff: Boolean = true): List<TrackRow> {
        val tracks = player.tracks[type] ?: return emptyList()
        return tracks
            .filter { includeOff || it.mpvId != -1 }
            .map { track ->
                val label = if (track.mpvId == -1) {
                    getString(R.string.track_off)
                } else {
                    track.name ?: getString(R.string.ui_track, track.mpvId)
                }
                TrackRow(track.mpvId, label, external = track.external)
            }
    }

    private fun openAudioTrackPanel() {
        AudioTrackPanel(
            this,
            onSelect = { id -> player.aid = id; recordAudioPreference(id); showControls() },
            onAddExternal = {
                openFilePickerFor(RCODE_EXTERNAL_AUDIO, R.string.open_external_audio) { result, data ->
                    if (result == RESULT_OK && data != null) {
                        val path = data.getStringExtra("path") ?: return@openFilePickerFor
                        val path2 = if (path.startsWith("content://")) translateContentUri(Uri.parse(path)) else path
                        addExternalTrack("audio-add", path2)
                    }
                }
            }
        ).show(binding.bottomControls, trackRows("audio"), player.aid)
    }

    private fun openSubtitlePanel() {
        SubtitlePanel(this, object : SubtitlePanel.Callbacks {
            override fun onSelectPrimary(sid: Int) { player.sid = sid; recordSubPreference(sid); showControls() }
            override fun onSelectSecondary(sid: Int) { player.secondarySid = sid; showControls() }
            override fun onSize(size: SubtitleOptions.Size) {
                MPVLib.setPropertyDouble("sub-scale", size.scale)
            }
            override fun onDelayMs(deltaMs: Int) {
                val cur = SubtitleOptions.secondsToMs(player.subDelay ?: 0.0)
                val next = cur + deltaMs
                player.subDelay = SubtitleOptions.msToSeconds(next)
                if (player.secondarySid != -1) {
                    player.secondarySubDelay = SubtitleOptions.msToSeconds(next)
                }
            }
            override fun onDualChanged(enabled: Boolean) {
                if (!enabled) player.secondarySid = -1
            }
            override fun onAddExternal() {
                openFilePickerFor(RCODE_EXTERNAL_SUB, R.string.open_external_sub) { result, data ->
                    if (result == RESULT_OK && data != null) {
                        val path = data.getStringExtra("path") ?: return@openFilePickerFor
                        val path2 = if (path.startsWith("content://")) translateContentUri(Uri.parse(path)) else path
                        addExternalTrack("sub-add", path2)
                    }
                }
            }
            override fun currentDelayMs(): Int = SubtitleOptions.secondsToMs(player.subDelay ?: 0.0)
            override fun currentScale(): Double = MPVLib.getPropertyDouble("sub-scale") ?: 1.0
            override fun currentSecondarySid(): Int = player.secondarySid
        }).show(binding.bottomControls, trackRows("sub", includeOff = false), player.sid, player.secondarySid != -1)
    }

    private fun openAspectRotatePanel() {
        AspectRotatePanel(this, object : AspectRotatePanel.Callbacks {
            override fun onMode(mode: AspectOptions.Mode) {
                rememberedAspectMode = mode
                val props = mode.toMpvProps()
                MPVLib.setPropertyString("video-aspect-override", props.aspectOverride)
                MPVLib.setPropertyDouble("panscan", props.panscan)
                showControls()
            }
            override fun onRotate(degrees: Int) {
                MPVLib.setPropertyInt("video-rotate", degrees)
                showControls()
            }
            override fun onMirror(enable: Boolean) {
                val vf = AspectOptions.toggleMirror(MPVLib.getPropertyString("vf"), enable)
                MPVLib.setPropertyString("vf", vf)
            }
            override fun currentVf(): String? = MPVLib.getPropertyString("vf")
            override fun currentRotate(): Int = MPVLib.getPropertyInt("video-rotate") ?: 0
        }).show(binding.bottomControls, rememberedAspectMode)
    }

    private fun openTopMenu() {
        val restoreState = pauseForDialog()

        fun addExternalThing(cmd: String, result: Int, data: Intent?) {
            if (result != RESULT_OK)
                return
            // file picker may return a content URI or a bare file path
            val path = data!!.getStringExtra("path")!!
            val path2 = if (path.startsWith("content://"))
                translateContentUri(Uri.parse(path))
            else
                path
            addExternalTrack(cmd, path2)
        }

        /******/
        val hiddenButtons = mutableSetOf<Int>()
        val buttons: MutableList<MenuItem> = mutableListOf(
                MenuItem(R.id.audioBtn) {
                    openFilePickerFor(RCODE_EXTERNAL_AUDIO, R.string.open_external_audio) { result, data ->
                        addExternalThing("audio-add", result, data)
                        restoreState()
                    }; false
                },
                MenuItem(R.id.subBtn) {
                    openFilePickerFor(RCODE_EXTERNAL_SUB, R.string.open_external_sub) { result, data ->
                        addExternalThing("sub-add", result, data)
                        restoreState()
                    }; false
                },
                MenuItem(R.id.playlistBtn) {
                    openPlaylistMenu(restoreState); false
                },
                MenuItem(R.id.backgroundBtn) {
                    // restoring state may (un)pause so do that first
                    restoreState()
                    backgroundPlayMode = "always"
                    player.paused = false
                    moveTaskToBack(true)
                    false
                },
                MenuItem(R.id.chapterBtn) {
                    val chapters = player.loadChapters()
                    if (chapters.isEmpty())
                        return@MenuItem true
                    val chapterArray = chapters.map {
                        val timecode = Utils.prettyTime(it.time.roundToInt())
                        if (!it.title.isNullOrEmpty())
                            getString(R.string.ui_chapter, it.title, timecode)
                        else
                            getString(R.string.ui_chapter_fallback, it.index+1, timecode)
                    }.toTypedArray()
                    val selectedIndex = MPVLib.getPropertyInt("chapter") ?: 0
                    with (AlertDialog.Builder(this)) {
                        setSingleChoiceItems(chapterArray, selectedIndex) { dialog, item ->
                            MPVLib.setPropertyInt("chapter", chapters[item].index)
                            dialog.dismiss()
                        }
                        setOnDismissListener { restoreState() }
                        create().show()
                    }; false
                },
                MenuItem(R.id.chapterPrev) {
                    MPVLib.command(arrayOf("add", "chapter", "-1")); true
                },
                MenuItem(R.id.chapterNext) {
                    MPVLib.command(arrayOf("add", "chapter", "1")); true
                },
                MenuItem(R.id.advancedBtn) { openAdvancedMenu(restoreState); false },
                MenuItem(R.id.orientationBtn) {
                    cycleOrientation()
                    true
                }
        )

        if (!isPlayingAudio)
            hiddenButtons.add(R.id.backgroundBtn)
        if ((MPVLib.getPropertyInt("chapter-list/count") ?: 0) == 0)
            hiddenButtons.add(R.id.rowChapter)
        /******/

        genericMenu(R.layout.dialog_top_menu, buttons, hiddenButtons, restoreState)
    }

    private fun genericPickerDialog(
        picker: PickerDialog, @StringRes titleRes: Int, property: String,
        restoreState: StateRestoreCallback
    ) {
        val dialog = with(AlertDialog.Builder(this)) {
            setTitle(titleRes)
            val inflater = LayoutInflater.from(context)
            setView(picker.buildView(inflater))
            setPositiveButton(R.string.dialog_ok) { _, _ ->
                picker.number?.let {
                    if (picker.isInteger())
                        MPVLib.setPropertyInt(property, it.toInt())
                    else
                        MPVLib.setPropertyDouble(property, it)
                }
            }
            setNegativeButton(R.string.dialog_cancel) { dialog, _ -> dialog.cancel() }
            setOnDismissListener { restoreState() }
            create()
        }

        picker.number = MPVLib.getPropertyDouble(property)
        dialog.show()
    }

    private fun openAdvancedMenu(restoreState: StateRestoreCallback) {
        /******/
        val hiddenButtons = mutableSetOf<Int>()
        val buttons: MutableList<MenuItem> = mutableListOf(
                MenuItem(R.id.subSeekPrev) {
                    MPVLib.command(arrayOf("sub-seek", "-1")); true
                },
                MenuItem(R.id.subSeekNext) {
                    MPVLib.command(arrayOf("sub-seek", "1")); true
                },
                MenuItem(R.id.statsBtn) {
                    MPVLib.command(arrayOf("script-binding", "stats/display-stats-toggle")); true
                },
                MenuItem(R.id.aspectBtn) {
                    val ratios = resources.getStringArray(R.array.aspect_ratios)
                    with (AlertDialog.Builder(this)) {
                        setItems(R.array.aspect_ratio_names) { dialog, item ->
                            if (ratios[item] == "panscan") {
                                MPVLib.setPropertyString("video-aspect-override", "-1")
                                MPVLib.setPropertyDouble("panscan", 1.0)
                            } else {
                                MPVLib.setPropertyString("video-aspect-override", ratios[item])
                                MPVLib.setPropertyDouble("panscan", 0.0)
                            }
                            dialog.dismiss()
                        }
                        setOnDismissListener { restoreState() }
                        create().show()
                    }; false
                },
        )

        val statsButtons = arrayOf(R.id.statsBtn1, R.id.statsBtn2, R.id.statsBtn3)
        for (i in 1..3) {
            buttons.add(MenuItem(statsButtons[i-1]) {
                MPVLib.command(arrayOf("script-binding", "stats/display-page-$i")); true
            })
        }

        // contrast, brightness and others get a -100 to 100 slider
        val basicIds = arrayOf(R.id.contrastBtn, R.id.brightnessBtn, R.id.gammaBtn, R.id.saturationBtn)
        val basicProps = arrayOf("contrast", "brightness", "gamma", "saturation")
        val basicTitles = arrayOf(R.string.contrast, R.string.video_brightness, R.string.gamma, R.string.saturation)
        basicIds.forEachIndexed { index, id ->
            buttons.add(MenuItem(id) {
                val slider = SliderPickerDialog(-100.0, 100.0, 1, R.string.format_fixed_number)
                genericPickerDialog(slider, basicTitles[index], basicProps[index], restoreState)
                false
            })
        }

        // audio / sub delay get a decimal picker
        buttons.add(MenuItem(R.id.audioDelayBtn) {
            val picker = DecimalPickerDialog(-600.0, 600.0)
            genericPickerDialog(picker, R.string.audio_delay, "audio-delay", restoreState)
            false
        })
        buttons.add(MenuItem(R.id.subDelayBtn) {
            val picker = SubDelayDialog(-600.0, 600.0)
            val dialog = with(AlertDialog.Builder(this)) {
                setTitle(R.string.sub_delay)
                val inflater = LayoutInflater.from(context)
                setView(picker.buildView(inflater))
                setPositiveButton(R.string.dialog_ok) { _, _ ->
                    picker.delay1?.let { player.subDelay = it }
                    picker.delay2?.let { player.secondarySubDelay = it }
                }
                setNegativeButton(R.string.dialog_cancel) { dialog, _ -> dialog.cancel() }
                setOnDismissListener { restoreState() }
                create()
            }

            picker.delay1 = player.subDelay ?: 0.0
            picker.delay2 = if (player.secondarySid != -1) player.secondarySubDelay else null
            dialog.show()
            false
        })

        if (player.vid == -1)
            hiddenButtons.addAll(arrayOf(R.id.rowVideo1, R.id.rowVideo2, R.id.aspectBtn))
        if (player.aid == -1 || player.vid == -1)
            hiddenButtons.add(R.id.audioDelayBtn)
        if (player.sid == -1)
            hiddenButtons.addAll(arrayOf(R.id.subDelayBtn, R.id.rowSubSeek))
        /******/

        genericMenu(R.layout.dialog_advanced_menu, buttons, hiddenButtons, restoreState)
    }

    private fun cycleOrientation() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_SCREEN_PORTRAIT))
            return
        // 标记为手动，避免后续 initial 刷新把方向打回默认竖屏
        autoRotationMode = "manual"
        val locked = requestedOrientation
        val landscape = when (locked) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE -> true
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT -> false
            // UNSPECIFIED / FULL_SENSOR 等：才回退到当前配置朝向
            else -> resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        }
        requestedOrientation = if (landscape)
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        else
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    private var activityResultCallbacks: MutableMap<Int, ActivityResultCallback> = mutableMapOf()
    private fun openFilePickerFor(requestCode: Int, title: String, skip: Int?, callback: ActivityResultCallback) {
        val intent = Intent(this, FilePickerActivity::class.java)
        intent.putExtra("title", title)
        intent.putExtra("allow_document", true)
        skip?.let { intent.putExtra("skip", it) }
        // start file picker at directory of current file
        val path = MPVLib.getPropertyString("path") ?: ""
        if (path.startsWith('/'))
            intent.putExtra("default_path", File(path).parent)

        activityResultCallbacks[requestCode] = callback
        startActivityForResult(intent, requestCode)
    }
    private fun openFilePickerFor(requestCode: Int, @StringRes titleRes: Int, callback: ActivityResultCallback) {
        openFilePickerFor(requestCode, getString(titleRes), null, callback)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        activityResultCallbacks.remove(requestCode)?.invoke(resultCode, data)
    }

    private fun refreshUi() {
        // forces update of entire UI, used when resuming the activity
        updatePlaybackStatus(psc.pause)
        updatePlaybackPos(
            psc.positionSec,
            updateTimeline = TimelinePlaybackSync.shouldUpdateTimeline(
                property = if (psc.positionFullSec != null) "time-pos/full" else "time-pos",
                hasPositionFullSec = psc.positionFullSec != null
            )
        )
        updatePlaybackDuration(psc.durationSec)
        updateAudioUI()
        updateOrientation()
        updateMetadataDisplay()
        updateDecoderButton()
        updateSpeedButton()
        updatePlaylistButtons()
        player.loadTracks()
    }

    private fun updateAudioUI() {
        // V1-UI-2: 固定 5 列底栏，不再动态搬移按钮组
        val shouldUseAudioUI = isPlayingAudioOnly()
        if (shouldUseAudioUI == useAudioUI)
            return
        useAudioUI = shouldUseAudioUI
        Log.v(TAG, "Audio UI: $useAudioUI")
        updateMetadataDisplay()
        updatePlaylistButtons()
        if (useAudioUI) showControls() else hideControls()
    }

    private fun updateMetadataDisplay() {
        val title = psc.meta.formatTitle()
        binding.titleTxt.text = if (useAudioUI) {
            listOfNotNull(title, psc.meta.formatArtistAlbum()).joinToString(" — ")
        } else {
            title
        }
    }

    private fun updatePlaybackPos(position: Int, updateTimeline: Boolean) {
        updateTopTime(position, psc.durationSec)
        if (!userIsOperatingSeekbar && !userIsOperatingTimeline)
            binding.playbackSeekbar.progress = position * SEEK_BAR_PRECISION

        // Note: do NOT add other update functions here just because this is called every second.
        // Use property observation instead.
        updateStats()
        if (!updateTimeline) return
        val timelinePos = psc.positionFullSec ?: position.toDouble()
        if (!userIsOperatingTimeline) {
            timelineController?.onPlaybackTime(timelinePos)
        } else {
            timelineController?.onMpvTimePos(timelinePos)
        }
    }

    private fun updatePlaybackDuration(duration: Int) {
        updateTopTime(psc.positionSec, duration)
        if (!userIsOperatingSeekbar && !userIsOperatingTimeline)
            binding.playbackSeekbar.max = duration * SEEK_BAR_PRECISION
        timelineController?.onDurationOrViewport(
            duration.toDouble().coerceAtLeast(0.1),
            binding.timelineMiniStrip.width.takeIf { it > 0 }?.toFloat()
                ?: resources.displayMetrics.widthPixels.toFloat()
        )
    }

    private fun updateTopTime(posSec: Int, durSec: Int) {
        binding.topTimeTxt.text = getString(
            R.string.ui_time_pair,
            SeekController.formatTime(posSec.toDouble()),
            SeekController.formatTime(durSec.toDouble())
        )
    }

    private fun updatePlaybackStatus(paused: Boolean) {
        val r = if (paused) R.drawable.ic_play_arrow_black_24dp else R.drawable.ic_pause_black_24dp
        binding.playBtn.setImageResource(r)

        updatePiPParams()
        if (paused) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        timelineController?.onHostPauseChanged(paused)
    }

    private fun updateDecoderButton() {
        // 解码按钮已移出底栏；Decode mode 在菜单中占位（V1-UI-3）
    }

    private fun updateSpeedButton() {
        binding.speedChip.text = SpeedPresets.formatLabel(psc.speed.toDouble())
    }

    private fun updatePlaylistButtons() {
        val plCount = psc.playlistCount
        val plPos = psc.playlistPos

        // C-I2：V3.5 固定 5 列，单集时也不 GONE，仅用 tint 表示不可用
        binding.prevBtn.visibility = View.VISIBLE
        binding.nextBtn.visibility = View.VISIBLE

        val g = ContextCompat.getColor(this, R.color.tint_disabled)
        val w = ContextCompat.getColor(this, R.color.tint_normal)
        val atStart = plCount <= 1 || plPos <= 0
        val atEnd = plCount <= 1 || plPos >= plCount - 1
        binding.prevBtn.imageTintList = ColorStateList.valueOf(if (atStart) g else w)
        binding.nextBtn.imageTintList = ColorStateList.valueOf(if (atEnd) g else w)
    }

    private fun updateOrientation(initial: Boolean = false) {
        // Android TV：无竖屏能力时保持横屏，勿强锁 portrait
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_SCREEN_PORTRAIT)) {
            if (initial)
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            return
        }

        // 运行时不覆盖用户手动横竖屏；也不再按片源宽高比自动横屏（Redroid 假旋转会导致画面只占上半屏）
        if (!initial)
            return

        requestedOrientation = when (autoRotationMode) {
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "device" -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            // auto / portrait / manual：默认竖屏；横屏仅菜单「切换显示方向」手动切换
            else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    @RequiresApi(26)
    private fun makeRemoteAction(@DrawableRes icon: Int, @StringRes title: Int, intentAction: String): RemoteAction {
        val intent = NotificationButtonReceiver.createIntent(this, intentAction)
        return RemoteAction(Icon.createWithResource(this, icon), getString(title), "", intent)
    }

    /**
     * Update Picture-in-picture parameters. Will only run if in PiP mode unless
     * `force` is set.
     */
    private fun updatePiPParams(force: Boolean = false) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O)
            return
        if (!isInPictureInPictureMode && !force)
            return

        val playPauseAction = if (psc.pause)
            makeRemoteAction(R.drawable.ic_play_arrow_black_24dp, R.string.btn_play, "PLAY_PAUSE")
        else
            makeRemoteAction(R.drawable.ic_pause_black_24dp, R.string.btn_pause, "PLAY_PAUSE")
        val actions = mutableListOf<RemoteAction>()
        if (psc.playlistCount > 1) {
            actions.add(makeRemoteAction(
                R.drawable.ic_skip_previous_black_24dp, R.string.dialog_prev, "ACTION_PREV"
            ))
            actions.add(playPauseAction)
            actions.add(makeRemoteAction(
                R.drawable.ic_skip_next_black_24dp, R.string.dialog_next, "ACTION_NEXT"
            ))
        } else {
            actions.add(playPauseAction)
        }

        val params = with(PictureInPictureParams.Builder()) {
            val aspect = player.getVideoAspect() ?: 0.0
            setAspectRatio(Rational(aspect.times(10000).toInt(), 10000))
            setActions(actions)
        }
        try {
            setPictureInPictureParams(params.build())
        } catch (e: IllegalArgumentException) {
            // Android has some limits of what the aspect ratio can be
            params.setAspectRatio(Rational(1, 1))
            setPictureInPictureParams(params.build())
        }
    }

    // Media Session handling

    private val mediaSessionCallback = object : MediaSessionCompat.Callback() {
        override fun onPause() {
            player.paused = true
        }
        override fun onPlay() {
            player.paused = false
        }
        override fun onSeekTo(pos: Long) {
            player.timePos = (pos / 1000.0)
        }
        override fun onSkipToNext() = playlistNext()
        override fun onSkipToPrevious() = playlistPrev()
        override fun onSetRepeatMode(repeatMode: Int) {
            MPVLib.setPropertyString("loop-playlist",
                if (repeatMode == PlaybackStateCompat.REPEAT_MODE_ALL) "inf" else "no")
            MPVLib.setPropertyString("loop-file",
                if (repeatMode == PlaybackStateCompat.REPEAT_MODE_ONE) "inf" else "no")
        }
        override fun onSetShuffleMode(shuffleMode: Int) {
            player.changeShuffle(false, shuffleMode == PlaybackStateCompat.SHUFFLE_MODE_ALL)
        }
    }

    private fun initMediaSession(): MediaSessionCompat {
        /*
            https://developer.android.com/guide/topics/media-apps/working-with-a-media-session
            https://developer.android.com/guide/topics/media-apps/audio-app/mediasession-callbacks
            https://developer.android.com/reference/android/support/v4/media/session/MediaSessionCompat
         */
        val session = MediaSessionCompat(this, TAG)
        session.setFlags(0)
        session.setCallback(mediaSessionCallback)
        return session
    }

    private fun updateMediaSession() {
        synchronized (psc) {
            mediaSession?.let { psc.write(it) }
        }
    }

    // mpv events

    private fun eventPropertyUi(property: String, dummy: Any?, metaUpdated: Boolean) {
        if (!activityIsForeground) return
        when (property) {
            "current-tracks/audio/selected", "current-tracks/video/image" -> updateAudioUI()
            "hwdec-current" -> updateDecoderButton()
        }
        if (metaUpdated)
            updateMetadataDisplay()
    }

    private fun eventPropertyUi(property: String, value: Boolean) {
        if (!activityIsForeground) return
        when (property) {
            "pause" -> updatePlaybackStatus(value)
            "mute" -> { // indirectly from updateAudioPresence()
                updateAudioUI()
            }
        }
    }

    private fun eventPropertyUi(property: String, value: Long) {
        if (!activityIsForeground) return
        when (property) {
            "time-pos" -> updatePlaybackPos(
                psc.positionSec,
                updateTimeline = TimelinePlaybackSync.shouldUpdateTimeline(
                    property = "time-pos",
                    hasPositionFullSec = psc.positionFullSec != null
                )
            )
            "playlist-pos", "playlist-count" -> updatePlaylistButtons()
        }
    }

    private fun eventPropertyUi(property: String, value: Double) {
        if (!activityIsForeground) return
        when (property) {
            "time-pos/full" -> updatePlaybackPos(
                psc.positionSec,
                updateTimeline = TimelinePlaybackSync.shouldUpdateTimeline(
                    property = "time-pos/full",
                    hasPositionFullSec = psc.positionFullSec != null
                )
            )
            "duration/full" -> updatePlaybackDuration(psc.durationSec)
            "video-params/aspect", "video-params/rotate" -> {
                updateOrientation()
                updatePiPParams()
            }
        }
    }

    private fun eventPropertyUi(property: String, value: String, metaUpdated: Boolean) {
        if (!activityIsForeground) return
        when (property) {
            "speed" -> updateSpeedButton()
        }
        if (metaUpdated)
            updateMetadataDisplay()
    }

    private fun eventUi(eventId: Int) {
        if (!activityIsForeground) return
        if (eventId == MpvEvent.MPV_EVENT_PLAYBACK_RESTART) {
            timelineController?.onMpvPlaybackRestart()
            // V1.6 通知偏好 applier（当前空实现，保留以维持状态机完整性）
            trackPrefApplier.onPlaybackRestart()
        }
    }

    override fun eventProperty(property: String) {
        if (trackPrefSession.isDestroyed()) return
        val metaUpdated = psc.update(property)
        if (metaUpdated)
            updateMediaSession()
        if (property == "loop-file" || property == "loop-playlist") {
            mediaSession?.setRepeatMode(when (player.getRepeat()) {
                2 -> PlaybackStateCompat.REPEAT_MODE_ONE
                1 -> PlaybackStateCompat.REPEAT_MODE_ALL
                else -> PlaybackStateCompat.REPEAT_MODE_NONE
            })
        } else if (property == "current-tracks/audio/selected") {
            updateAudioPresence()
            player.refreshPlaybackTimingPolicy()
        }

        if (property == "pause" || property == "current-tracks/audio/selected")
            handleAudioFocus()

        if (property == "track-list") {
            // 偏好恢复不属于前台 UI；后台播放时也必须处理。
            val generation = trackPrefSession.currentGeneration()
            eventUiHandler.post {
                if (!trackPrefSession.isCurrent(generation)) return@post
                val path = try {
                    MPVLib.getPropertyString("path")
                } catch (_: Exception) {
                    null
                }
                if (path == null || path != currentFilepath) return@post
                player.loadTracks()
                consumePendingTrackAdditions(generation)
                applyTrackPreferences()
            }
            return
        }

        if (!activityIsForeground) return
        eventUiHandler.post { eventPropertyUi(property, null, metaUpdated) }
    }

    override fun eventProperty(property: String, value: Boolean) {
        if (trackPrefSession.isDestroyed()) return
        val metaUpdated = psc.update(property, value)
        if (metaUpdated)
            updateMediaSession()
        if (property == "shuffle") {
            mediaSession?.setShuffleMode(if (value)
                PlaybackStateCompat.SHUFFLE_MODE_ALL
            else
                PlaybackStateCompat.SHUFFLE_MODE_NONE)
        } else if (property == "mute") {
            updateAudioPresence()
        }

        if (metaUpdated || property == "mute")
            handleAudioFocus()

        if (!activityIsForeground) return
        eventUiHandler.post { eventPropertyUi(property, value) }
    }

    override fun eventProperty(property: String, value: Long) {
        if (trackPrefSession.isDestroyed()) return
        if (psc.update(property, value))
            updateMediaSession()

        if (!activityIsForeground) return
        eventUiHandler.post { eventPropertyUi(property, value) }
    }

    override fun eventProperty(property: String, value: Double) {
        if (trackPrefSession.isDestroyed()) return
        if (psc.update(property, value))
            updateMediaSession()

        if (!activityIsForeground) return
        eventUiHandler.post { eventPropertyUi(property, value) }
    }

    override fun eventProperty(property: String, value: String) {
        if (trackPrefSession.isDestroyed()) return
        val metaUpdated = psc.update(property, value)
        if (metaUpdated)
            updateMediaSession()

        if (!activityIsForeground) return
        eventUiHandler.post { eventPropertyUi(property, value, metaUpdated) }
    }

    override fun event(eventId: Int) {
        if (trackPrefSession.isDestroyed()) return
        if (eventId == MpvEvent.MPV_EVENT_END_FILE) {
            MPVLib.smbSetActivePlayPath(activePlaybackOwnerId, null)
            psc.eof()
            updateMediaSession()
        }

        if (eventId == MpvEvent.MPV_EVENT_SHUTDOWN)
            finishWithResult(if (playbackHasStarted) RESULT_OK else RESULT_CANCELED)

        if (eventId == MpvEvent.MPV_EVENT_START_FILE) {
            // 先在回调线程使旧会话立即失效，主线程排队任务只能处理本代。
            val generation = trackPrefSession.startNewSession()
            trackPrefScanJob?.cancel()
            pendingSubtitleAdd.clear()
            pendingAudioAdd.clear()
            currentFilepath = null
            MPVLib.smbSetActivePlayPath(activePlaybackOwnerId, null)
            val cmds = onloadCommands.toTypedArray()
            onloadCommands.clear()
            for (c in cmds)
                MPVLib.command(c)
            if (this.statsLuaMode > 0 && !playbackHasStarted) {
                MPVLib.command(arrayOf("script-binding", "stats/display-page-${this.statsLuaMode}-toggle"))
            }

            playbackHasStarted = true

            // path 是 mpv 当前实际播放项，覆盖 Intent append 和播放列表切换场景。
            val uri = try {
                MPVLib.getPropertyString("path")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to read mpv path at START_FILE: ${e.message}")
                null
            }
            if (uri == null) {
                Log.w(TAG, "mpv path is unavailable at START_FILE; skip track preference")
            } else {
                MPVLib.smbSetActivePlayPath(activePlaybackOwnerId, uri)
                eventUiHandler.post {
                    if (!trackPrefSession.isCurrent(generation)) return@post
                    currentFilepath = uri
                    timelineController?.setPlaybackUri(uri)
                    startTrackPreferenceSession(uri, generation)
                }
            }
        }

        if (!activityIsForeground) return
        eventUiHandler.post { eventUi(eventId) }
    }

    // Gesture handler

    private var initialSeek = 0f
    private var initialBright = 0f
    private var initialVolume = 0
    private var maxVolume = 0
    /** 0 = initial, 1 = paused, 2 = was already paused */
    private var pausedForSeek = 0

    private fun fadeGestureText() {
        fadeHandler.removeCallbacks(fadeRunnable3)
        binding.gestureTextView.visibility = View.VISIBLE

        fadeHandler.postDelayed(fadeRunnable3, 500L)
    }

    override fun onPropertyChange(p: PropertyChange, diff: Float) {
        // H2-1 修复：Activity 退后台/销毁后，longPressHandler 仍可能投递 longPressRunnable
        // 触发 onPropertyChange(LongPressSpeed) 操作已销毁的 player，需入口守卫
        if (!activityIsForeground) return
        if (userIsOperatingTimeline || !timelineGestureLock.allowsVideoGestures()) {
            if (p == PropertyChange.Seek || p == PropertyChange.Finalize) return
        }
        val gestureTextView = binding.gestureTextView
        when (p) {
            /* Drag gestures */
            PropertyChange.Init -> {
                mightWantToToggleControls = false

                initialSeek = (psc.position / 1000f)
                initialBright = Utils.getScreenBrightness(this) ?: 0.5f
                with (audioManager!!) {
                    initialVolume = getStreamVolume(STREAM_TYPE)
                    maxVolume = if (isVolumeFixed)
                        0
                    else
                        getStreamMaxVolume(STREAM_TYPE)
                }
                if (!isPlayingAudio)
                    maxVolume = 0 // disallow volume gesture if no audio
                pausedForSeek = 0

                fadeHandler.removeCallbacks(fadeRunnable3)
                gestureTextView.visibility = View.VISIBLE
                gestureTextView.text = ""
            }
            PropertyChange.Seek -> {
                // disable seeking when duration is unknown
                val duration = (psc.duration / 1000f)
                if (duration == 0f || initialSeek < 0)
                    return
                if (smoothSeekGesture && pausedForSeek == 0) {
                    pausedForSeek = if (psc.pause) 2 else 1
                    if (pausedForSeek == 1)
                        player.paused = true
                }

                val newPosExact = (initialSeek + diff).coerceIn(0f, duration)
                val newPos = newPosExact.roundToInt()
                val newDiff = (newPosExact - initialSeek).roundToInt()
                // 视频区横滑与时间线共用 Gate，避免与 Scrub 并发
                `is`.xyz.mpv.timeline.MpvCommandGate.execute {
                    try {
                        if (smoothSeekGesture) {
                            player.timePos = newPosExact.toDouble()
                        } else {
                            MPVLib.command(arrayOf("seek", "$newPosExact", "absolute+keyframes"))
                        }
                    } catch (_: Throwable) { /* 手势 seek 降级 */ }
                }
                // Note: don't call updatePlaybackPos() here because mpv will seek a timestamp
                // actually present in the file, and not the exact one we specified.

                val posText = Utils.prettyTime(newPos)
                val diffText = Utils.prettyTime(newDiff, true)
                gestureTextView.text = getString(R.string.ui_seek_distance, posText, diffText)
            }
            PropertyChange.Volume -> {
                if (maxVolume == 0)
                    return
                val newVolume = (initialVolume + (diff * maxVolume).toInt()).coerceIn(0, maxVolume)
                val newVolumePercent = 100 * newVolume / maxVolume
                audioManager!!.setStreamVolume(STREAM_TYPE, newVolume, 0)

                gestureTextView.text = getString(R.string.ui_volume, newVolumePercent)
            }
            PropertyChange.Bright -> {
                val lp = window.attributes
                val newBright = (initialBright + diff).coerceIn(0f, 1f)
                lp.screenBrightness = newBright
                window.attributes = lp

                gestureTextView.text = getString(R.string.ui_brightness, (newBright * 100).roundToInt())
            }
            PropertyChange.Finalize -> {
                if (pausedForSeek == 1)
                    player.paused = false
                gestureTextView.visibility = View.GONE
            }

            /* Tap gestures */
            PropertyChange.SeekFixed -> {
                val seekTime = diff * 10f
                val newPos = psc.positionSec + seekTime.toInt() // only for display
                MPVLib.command(arrayOf("seek", seekTime.toString(), "relative"))

                val diffText = Utils.prettyTime(seekTime.toInt(), true)
                gestureTextView.text = getString(R.string.ui_seek_distance, Utils.prettyTime(newPos), diffText)
                fadeGestureText()
            }
            PropertyChange.PlayPause -> player.cyclePause()
            PropertyChange.Custom -> {
                val keycode = 0x10002 + diff.toInt()
                MPVLib.command(arrayOf("keypress", "0x%x".format(keycode)))
            }

            /* V2-INTERACT-1 切片 A：长按倍速
             * diff > 0.5f 表示进入倍速；diff == 0.0f 表示退出倍速（松手或第二指落下）
             * 进入时保存原速并切换到 longPressSpeedTarget，退出时恢复原速并释放 VIDEO 锁（H1）
             * 倍速期间不调度 seek/截图/解码/SMB（与时间线手势锁配合，避免热路径干扰） */
            PropertyChange.LongPressSpeed -> {
                if (diff > 0.5f) {
                    savedPlaybackSpeed = player.playbackSpeed ?: 1.0
                    player.playbackSpeed = longPressSpeedTarget
                    gestureTextView.text = getString(R.string.long_press_speed_label) + " " +
                        String.format("%.1f×", longPressSpeedTarget)
                    gestureTextView.visibility = View.VISIBLE
                } else {
                    player.playbackSpeed = savedPlaybackSpeed
                    gestureTextView.visibility = View.GONE
                    // H1：退出倍速必须释放 VIDEO 锁，避免锁泄漏
                    timelineGestureLock.release(GestureLockOwner.VIDEO)
                }
            }
        }
    }

    // V2-INTERACT-1 切片 A：TouchGesturesObserver 调度长按检查
    // 每次 ACTION_DOWN 调度一次，500ms 后回调 gestures.checkLongPress()
    // 先 removeCallbacks 避免重复调度
    override fun scheduleLongPressCheck() {
        longPressHandler.removeCallbacks(longPressRunnable)
        longPressHandler.postDelayed(longPressRunnable, 500L)
    }

    // V2-INTERACT-1 切片 D：收藏当前播放文件
    // 从 currentFilepath 解析 rootId（C1 修复：不再从 intent extra 取）
    // rootId 解析失败（nassmb:// 但 URI 异常）→ Toast 拒绝并返回（M4 修复）
    // path+rootId 去重：已存在则 Toast 提示，否则新增
    // H2-2 修复：对齐 saveRecent 模式加 try-catch，避免数据库异常被 GlobalScope 静默吞掉
    private fun addCurrentFavorite() {
        val path = currentFilepath ?: run {
            Toast.makeText(this, R.string.player_favorite_root_missing, Toast.LENGTH_SHORT).show()
            return
        }
        kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val dao = `is`.xyz.mpv.data.dao.ManualQuickAccessDao(this@MPVActivity)
                val result = `is`.xyz.mpv.player.FavoriteController.addFavorite(dao, path)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    val msgRes = when (result) {
                        `is`.xyz.mpv.player.AddFavoriteResult.Added -> R.string.player_favorite_added
                        `is`.xyz.mpv.player.AddFavoriteResult.Updated -> R.string.player_favorite_exists
                        `is`.xyz.mpv.player.AddFavoriteResult.RejectedRootMissing -> R.string.player_favorite_root_missing
                    }
                    Toast.makeText(this@MPVActivity, msgRes, Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.w(TAG, "addCurrentFavorite failed: ${e.message}")
            }
        }
    }

    companion object {
        private val nextActivePlaybackOwnerId = AtomicLong(0)
        private const val TAG = "mpv"
        // how long should controls be displayed on screen (ms)
        private const val CONTROLS_DISPLAY_TIMEOUT = 3000L
        private const val EXTERNAL_TRACK_SETTLE_MS = 1000L
        private const val PENDING_TRACK_ADD_TIMEOUT_MS = 5000L
        // how long controls fade to disappear (ms)
        private const val CONTROLS_FADE_DURATION = 500L
        // smallest aspect ratio that is considered non-square
        private const val ASPECT_RATIO_MIN = 1.2f // covers 5:4 and up
        // fraction to which audio volume is ducked on loss of audio focus
        private const val AUDIO_FOCUS_DUCKING = 0.5f
        // request codes for invoking other activities
        private const val RCODE_EXTERNAL_AUDIO = 1000
        private const val RCODE_EXTERNAL_SUB = 1001
        private const val RCODE_LOAD_FILE = 1002
        // action of result intent
        private const val RESULT_INTENT = "is.xyz.mpv.MPVActivity.result"
        // stream type used with AudioManager
        private const val STREAM_TYPE = AudioManager.STREAM_MUSIC
        // precision used by seekbar (1/s)
        private const val SEEK_BAR_PRECISION = 2
    }
}
