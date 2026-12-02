package `is`.xyz.mpv

import `is`.xyz.mpv.player.AppendFailureInbox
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
import `is`.xyz.mpv.player.CurrentMediaDeleteCoordinator
import `is`.xyz.mpv.player.CurrentMediaPlaylistPlan
import `is`.xyz.mpv.player.CurrentMediaPlaylistPlanner
import `is`.xyz.mpv.player.ActivityUiGate
import `is`.xyz.mpv.player.PlaybackOrigin
import `is`.xyz.mpv.player.PlaybackRequestLifecycle
import `is`.xyz.mpv.player.PlaybackResumePolicy
import `is`.xyz.mpv.player.PlaybackIntentController
import `is`.xyz.mpv.player.PlaybackFailureNotice
import `is`.xyz.mpv.player.PlayerActivityOwner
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
import `is`.xyz.mpv.data.RecentPlaybackRecorder
import `is`.xyz.mpv.data.dao.ManualRecentDao
import `is`.xyz.mpv.data.dao.ManualRecycleBinDao
import `is`.xyz.mpv.data.dao.ManualRecycleBinTransactionStore
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.settings.PathRedactor
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbRoot
import `is`.xyz.mpv.smb.SmbUriBuilder
import `is`.xyz.mpv.smb.toSmbRoot
import `is`.xyz.mpv.trash.RecycleBinManager
import `is`.xyz.mpv.trash.DeletePlan
import `is`.xyz.mpv.player.PlaybackCheckpointController
import `is`.xyz.mpv.player.PlaybackPositionLedger
import `is`.xyz.mpv.player.PendingPlaylistStartController
import `is`.xyz.mpv.player.PlaylistNavigationController
import `is`.xyz.mpv.player.PlaylistStartAction
import `is`.xyz.mpv.player.BrowserReturnPolicy
import `is`.xyz.mpv.player.BrowserReturnTarget
import `is`.xyz.mpv.timeline.GestureLockOwner
import `is`.xyz.mpv.timeline.MpvCommandGate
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
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import java.util.concurrent.Future

typealias ActivityResultCallback = (Int, Intent?) -> Unit
typealias StateRestoreCallback = () -> Unit

private data class ParsedPlaybackRequest(
    val filepath: String,
    val playlistStartIndex: Int?,
    val startPositionMs: Long? = null,
)

class MPVActivity : AppCompatActivity(), MPVLib.EventObserver, TouchGesturesObserver {
    // for calls to eventUi() and eventPropertyUi()
    private val eventUiHandler = Handler(Looper.getMainLooper())
    // for use with fadeRunnable1..3
    private val fadeHandler = Handler(Looper.getMainLooper())
    // for use with stopServiceRunnable
    private val stopServiceHandler = Handler(Looper.getMainLooper())

    // 所有前台 UI 异步任务都在执行时再次校验 token，后台或销毁后自动丢弃。
    private val activityUiGate = ActivityUiGate()
    // 媒体切换后，旧媒体排队的 seek 不得作用到新媒体。
    private val playbackCommandGeneration = AtomicLong(0L)
    private val nativePlaybackCommandLock = Any()
    @Volatile
    private var navigatingAwayFrom: PlaybackRequestLifecycle.Attempt? = null

    private fun invalidateMpvMediaGeneration() {
        playbackCommandGeneration.incrementAndGet()
        `is`.xyz.mpv.timeline.MpvCommandGate.invalidateMediaGeneration()
    }

    private fun nativePlayingEntryId(): Long? {
        if (activityUiGate.isDestroyed()) return null
        // START_FILE can lag behind the item libmpv is already playing.
        val index = MPVLib.getPropertyInt("playlist-playing-pos")?.takeIf { it >= 0 } ?: return null
        val entryId = MPVLib.getPropertyString("playlist/$index/id")?.toLongOrNull()
        return entryId?.takeIf { it > 0L && index == MPVLib.getPropertyInt("playlist-playing-pos") }
    }

    private fun ownsNativePlayback(attempt: PlaybackRequestLifecycle.Attempt?): Boolean =
        attempt != null && navigatingAwayFrom !== attempt && playbackRequests.playing() === attempt &&
            nativePlayingEntryId() == attempt.entryId && MPVLib.playbackEntryEpoch() == attempt.entryEpoch

    private fun postActivityUi(action: () -> Unit) {
        val token = activityUiGate.captureUiToken() ?: return
        eventUiHandler.post {
            if (activityUiGate.isCurrent(token)) action()
        }
    }

    private fun executeMpvCommand(action: () -> Unit) {
        val gestureEpoch = MpvCommandGate.currentGestureEpoch()
        val command = captureMpvCommand(action = action) ?: return
        MpvCommandGate.execute {
            if (gestureEpoch == MpvCommandGate.currentGestureEpoch()) command()
        }
    }

    private fun captureMpvCommand(
        mediaGeneration: Long = playbackCommandGeneration.get(),
        action: () -> Unit,
    ): (() -> Unit)? {
        val token = activityUiGate.captureCommandToken() ?: return null
        if (mediaGeneration != playbackCommandGeneration.get()) return null
        val gateMediaGeneration = MpvCommandGate.currentMediaGeneration()
        return {
            if (activityUiGate.isCommandCurrent(token) &&
                mediaGeneration == playbackCommandGeneration.get() &&
                gateMediaGeneration == MpvCommandGate.currentMediaGeneration()
            ) {
                action()
            }
        }
    }

    private enum class SeekInput { POSITION, PROGRESS_BAR, KEYFRAME, RELATIVE }

    private fun executeUserSeek(
        value: Double,
        input: SeekInput,
        mediaGeneration: Long = playbackCommandGeneration.get(),
    ) {
        if (deleteBusy || !value.isFinite()) return
        val attempt = playbackRequests.playing() ?: return
        val command = captureMpvCommand(mediaGeneration) {
            synchronized(nativePlaybackCommandLock) {
                if (!ownsNativePlayback(attempt) || deleteBusy ||
                    mediaGeneration != playbackCommandGeneration.get()
                ) return@synchronized
                val live = readNativePosition(attempt)
                val duration = currentSeekDurationSec()
                if (input == SeekInput.PROGRESS_BAR && duration == null) return@synchronized
                val prior = live?.sample?.positionMs
                val relative = input == SeekInput.RELATIVE
                val requested = if (relative) (prior ?: psc.position).coerceAtLeast(0L) / 1000.0 + value else value
                val target = requested.coerceIn(0.0, duration ?: Double.POSITIVE_INFINITY)
                val args = when (input) {
                    SeekInput.POSITION -> arrayOf("set", "time-pos", target.toString())
                    SeekInput.PROGRESS_BAR -> arrayOf("seek", target.toString(), "absolute+exact")
                    SeekInput.KEYFRAME -> arrayOf("seek", target.toString(), "absolute+keyframes")
                    SeekInput.RELATIVE -> arrayOf("seek", value.toString(), "relative")
                }
                attempt.position.snapshot(live?.sample, live?.seeking == true)
                val replyId = nextUserSeekReplyId.incrementAndGet()
                if (MPVLib.seekForEntry(attempt.entryId, attempt.entryEpoch, args, replyId) >= 0) {
                    attempt.position.seekAccepted((target * 1_000.0).roundToLong(), prior, replyId)
                }
            }
        } ?: return
        timelineController?.onHostSeekRequested(command) ?: MpvCommandGate.execute(command)
    }

    private fun <T> submitMpvCommand(action: () -> T): Future<T>? {
        val token = activityUiGate.captureCommandToken() ?: return null
        val mediaGeneration = playbackCommandGeneration.get()
        val gateMediaGeneration = `is`.xyz.mpv.timeline.MpvCommandGate.currentMediaGeneration()
        val gestureEpoch = `is`.xyz.mpv.timeline.MpvCommandGate.currentGestureEpoch()
        return `is`.xyz.mpv.timeline.MpvCommandGate.submitForMediaAndGestureGeneration(
            expectedMediaGeneration = gateMediaGeneration,
            expectedGestureEpoch = gestureEpoch
        ) {
            if (!activityUiGate.isCommandCurrent(token) ||
                mediaGeneration != playbackCommandGeneration.get()
            ) {
                throw CancellationException("activity destroyed")
            }
            action()
        }
    }

    /**
     * DO NOT USE THIS
     */
    private var activityIsStopped = false

    private var didResumeBackgroundPlayback = false
    private var pausedForMultiWindow = false
    private class SeekBarDrag(val mediaGeneration: Long, val durationSec: Double)
    private var seekBarDrag: SeekBarDrag? = null
    private var seekBarTracking = false
    private var seekBarCancelled = false
    private val userIsOperatingSeekbar: Boolean
        get() = seekBarDrag?.mediaGeneration == playbackCommandGeneration.get()
    private var userIsOperatingTimeline = false
    private val timelineGestureLock = TimelineGestureLock()
    private var timelineController: TimelineController? = null

    private var toast: Toast? = null

    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequestCompat? = null
    private var audioFocusInterruption: PlaybackIntentController.Token? = null
    private var audioFocusDucked = false

    private val psc = Utils.PlaybackStateCache()
    private var mediaSession: MediaSessionCompat? = null

    // 当前播放路径，用于写入最近播放（V1-UI-1 Task 12）
    @Volatile
    private var currentFilepath: String? = null
    private val pendingPlaylistStartController = PendingPlaylistStartController()
    private var pendingPlaylistStartRetry: Runnable? = null
    private val activePlaybackOwnerId = nextActivePlaybackOwnerId.incrementAndGet()

    // V1.7-A：本地播放历史唯一事实源与检查点调度器。
    private val recentPlaybackRecorder by lazy {
        RecentPlaybackRecorder(ManualRecentDao(applicationContext))
    }
    private val checkpointController = PlaybackCheckpointController()
    private val historyWork = SupervisorJob()
    private val historyScope = CoroutineScope(historyWork + Dispatchers.IO)
    @Volatile
    private var historyGeneration = 0L
    @Volatile
    private var historyAttempt: PlaybackRequestLifecycle.Attempt? = null
    @Volatile
    private var pendingHistory: RecentEntity? = null
    @Volatile
    private var historyQueryFinished = false
    @Volatile
    private var historyQueryRetryAfterMs = Long.MAX_VALUE
    @Volatile
    private var historyResumeNeedsPosition = false
    @Volatile
    private var historyFileLoaded = false
    @Volatile
    private var historyExitRequested = false
    @Volatile
    private var historyDeleteRequested = false
    private var historyQueryJob: Job? = null
    private data class WaitingCheckpoint(val previousWrite: Job?, val write: Job)
    private class HistoryRead {
        val result = CompletableDeferred<Result<RecentEntity?>>()
        var waitingWrite: WaitingCheckpoint? = null
    }
    @Volatile
    private var historyRead: HistoryRead? = null
    @Volatile
    private var historyWriteJob: Job? = null

    private val playbackIntent = PlaybackIntentController()

    // This identity changes at an accepted START_FILE. Command fences can also change while the
    // same item is still selected, so they must not discard the user's saved pause intent.
    private fun currentPlaybackMedia() = trackPrefSession.currentGeneration()

    private fun requestPlaybackPause(paused: Boolean? = null) {
        submitUserPlaybackIntent(paused)
    }

    private fun submitUserPlaybackIntent(paused: Boolean?, afterApplied: (() -> Unit)? = null) {
        if (activityUiGate.isDestroyed() || deleteBusy || (pendingPlayback != null && !playerReady)) return
        val command = playbackIntent.request(
            currentPlaybackMedia(), player.paused ?: psc.pause, paused,
        )
        applyPlaybackIntent(command, afterApplied)
    }

    private fun applyPlaybackIntent(
        command: PlaybackIntentController.Command?,
        afterApplied: (() -> Unit)? = null,
    ) {
        if (command == null || activityUiGate.isDestroyed() || deleteBusy) return
        val attempt = playbackRequests.playing() ?: return
        val commandGeneration = playbackCommandGeneration.get()
        fun isCurrent() = playbackRequests.playing() === attempt &&
            command.revision == playbackIntent.revision &&
            command.media == currentPlaybackMedia() &&
            commandGeneration == playbackCommandGeneration.get()
        val timeline = timelineController
        val queuedPlayback = captureMpvCommand {
            synchronized(nativePlaybackCommandLock) {
                if (isCurrent() && ownsNativePlayback(attempt)) {
                    player.paused = command.paused
                    if (!command.paused) attempt.position.playbackResumed()
                    if (afterApplied != null) postActivityUi { if (isCurrent()) afterApplied() }
                }
            }
        } ?: return
        val queueCommand = {
            timeline?.enqueueHostCommand(resumesPlayback = !command.paused, command = queuedPlayback)
                ?: MpvCommandGate.execute(queuedPlayback)
        }
        timeline?.onHostPlaybackRequested()
        if (!command.paused && timeline != null) {
            timeline.onHostResuming(queueCommand, onUnavailable = {
                if (isCurrent()) {
                    playbackIntent.commandUnavailable(command)
                    showToast(getString(R.string.playback_resume_unavailable))
                }
            }, cancelOnGestureChange = false)
        } else {
            queueCommand()
        }
    }

    private fun beginPlaybackInterruption(kind: PlaybackIntentController.Interruption): PlaybackIntentController.Token {
        val interrupted = playbackIntent.interrupt(
            currentPlaybackMedia(), player.paused ?: psc.pause, kind,
        )
        applyPlaybackIntent(interrupted.command)
        return interrupted.token
    }

    private fun endPlaybackInterruption(token: PlaybackIntentController.Token) {
        applyPlaybackIntent(playbackIntent.release(currentPlaybackMedia(), token))
    }

    @Volatile
    private var historyResumeSuppressed = false
    private val historySwitchToken = AtomicLong(0L)
    private var recoveryWriteFenceGeneration = 0L
    private var recoveryWriteFencePositionMs = 0L

    // V1.7-A：当前媒体删除会话；所有真正的 I/O 均在停止并释放路径后执行。
    private val deleteCoordinator = CurrentMediaDeleteCoordinator()
    private val deleteHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var deleteBusy = false
    private var deleteSessionId = 0L
    private var deleteTarget: CurrentDeleteTarget? = null
    private var deleteRecoverySnapshot: CurrentMediaDeleteCoordinator.Snapshot? = null
    private var deleteRecoverySessionId = 0L
    private var deleteTimeoutRunnable: Runnable? = null
    private var deleteRecoveryMessageRes = R.string.player_delete_failed
    private var pendingDeleteSuccess: CurrentMediaDeleteCoordinator.Effect.Success? = null
    private var deleteHistoryRemoved = true
    private var deletePlaylistPlan: CurrentMediaPlaylistPlan? = null
    @Volatile
    private var deletingPlayback: PlaybackRequestLifecycle.Deletion? = null

    private data class CurrentDeleteTarget(
        val origin: PlaybackOrigin,
        val playbackUri: String,
        val smbRoot: SmbRoot? = null,
        val smbDeletePlan: DeletePlan? = null,
    )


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
    private var longPressSpeedActive = false
    private var longPressSpeedMediaGeneration: Long? = null
    private var speedOverrideEntry: PlaybackRequestLifecycle.Attempt? = null
    private data class CarriedPlaybackSpeed(val entry: PlaybackRequestLifecycle.Attempt, val speed: Double)
    private var carriedPlaybackSpeed: CarriedPlaybackSpeed? = null
    // 长按倍速目标速度（从 prefs 读取，默认 2.0）
    private var longPressSpeedTarget: Double = 2.0
    // 长按检查调度器：500ms 后回调 gestures.checkLongPress()
    private val longPressHandler = Handler(Looper.getMainLooper())
    private val longPressRunnable = Runnable {
        if (videoPressMediaGeneration != playbackCommandGeneration.get()) return@Runnable
        if (activityUiGate.allowsGestures()) gestures.checkLongPress()
    }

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

    private fun currentSeekDurationSec(): Double? {
        val observed = (psc.duration / 1000.0).takeIf { it > 0.0 }
        if (!playerReady) return observed
        val attempt = playbackRequests.playing()
        if (!ownsNativePlayback(attempt)) return null
        val live = MPVLib.getPropertyDouble("duration")?.takeIf { it.isFinite() && it > 0.0 }
        return if (ownsNativePlayback(attempt)) live ?: observed else null
    }

    private val seekBarChangeListener = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
            if (!fromUser || deleteBusy || userIsOperatingTimeline) return
            val generation = playbackCommandGeneration.get()
            if (!seekBarTracking) {
                val duration = currentSeekDurationSec() ?: return
                if (timelineGestureLock.allowsSeekBar()) {
                    // Android reports keyboard and accessibility changes without a touch lifecycle.
                    submitSeekBarTarget(generation, (progress.toDouble() / SEEK_BAR_PRECISION).coerceIn(0.0, duration))
                }
                return
            }
            val drag = seekBarDrag?.takeIf { it.mediaGeneration == generation } ?: return
            val ui = seekController.onProgress(progress, drag.durationSec)
            binding.seekBubble.visibility = View.VISIBLE
            binding.seekBubble.text = ui.bubbleText
        }

        override fun onStartTrackingTouch(seekBar: SeekBar) {
            seekBarTracking = true
            if (deleteBusy || userIsOperatingTimeline || !timelineGestureLock.allowsSeekBar()) return
            val generation = playbackCommandGeneration.get()
            val duration = currentSeekDurationSec() ?: return
            timelineGestureLock.tryAcquire(GestureLockOwner.SEEKBAR)
            seekBarDrag = SeekBarDrag(generation, duration)
            seekBarCancelled = false
            seekBar.max = (duration * SEEK_BAR_PRECISION).roundToInt().coerceAtLeast(1)
            // C-I3：同步当前 progress，避免松手提交上一次拖动目标
            val ui = seekController.onStart(seekBar.progress, duration)
            binding.seekBubble.visibility = View.VISIBLE
            binding.seekBubble.text = ui.bubbleText
            showControls()
        }

        override fun onStopTrackingTouch(seekBar: SeekBar) {
            val generation = seekBarDrag?.mediaGeneration
            val t = seekController.onStop()
            seekBarDrag = null
            seekBarTracking = false
            if (!deleteBusy && !userIsOperatingTimeline) {
                val duration = currentSeekDurationSec()
                seekBar.max = ((duration ?: 0.0) * SEEK_BAR_PRECISION).roundToInt()
                if (!seekBarCancelled && generation != null && generation == playbackCommandGeneration.get() &&
                    t != null && duration != null
                ) {
                    val target = t.coerceIn(0.0, duration)
                    seekBar.progress = (target * SEEK_BAR_PRECISION).roundToInt()
                    submitSeekBarTarget(generation, target)
                } else {
                    seekBar.progress = ((readSeekPositionSec() ?: 0.0) * SEEK_BAR_PRECISION).roundToInt()
                }
            }
            seekBarCancelled = false
            binding.seekBubble.visibility = View.GONE
            timelineGestureLock.release(GestureLockOwner.SEEKBAR)
            if (!deleteBusy) showControls()
        }
    }

    private fun submitSeekBarTarget(generation: Long, target: Double) {
        executeUserSeek(target, SeekInput.PROGRESS_BAR, generation)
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
        var currentListener: AnimatorListenerAdapter? = null

        fun cancelCurrent() {
            currentListener = null
            hasStarted = false
            if (!this@MPVActivity::binding.isInitialized) return
            binding.topBar.animate().setListener(null).cancel()
            binding.bottomControls.animate().setListener(null).cancel()
            binding.timelineDetailRoot.animate().setListener(null).cancel()
        }

        override fun run() {
            val animationToken = activityUiGate.captureUiToken() ?: return
            if (!controlPresentationAllowed()) {
                suspendControlPresentation()
                return
            }
            if (!controlsDisplayRequested || !controlPanelVisible() || controlsShouldBeVisible()) return
            cancelCurrent()
            val fadingDetail = detailPanelSelected
            val listener = object : AnimatorListenerAdapter() {
                override fun onAnimationStart(animation: Animator) {
                    if (currentListener === this) hasStarted = true
                }

                override fun onAnimationCancel(animation: Animator) {
                    if (currentListener !== this) return
                    currentListener = null
                    hasStarted = false
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (currentListener !== this) return
                    currentListener = null
                    hasStarted = false
                    if (!activityUiGate.isCurrent(animationToken)) return
                    if (!controlPresentationAllowed()) {
                        suspendControlPresentation()
                    } else if (controlsDisplayRequested && detailPanelSelected == fadingDetail) {
                        if (controlsShouldBeVisible()) showControls() else hideControls()
                    }
                }
            }
            currentListener = listener
            hasStarted = true
            if (fadingDetail) {
                binding.timelineDetailRoot.animate().alpha(0f)
                    .setDuration(CONTROLS_FADE_DURATION).setListener(listener).start()
            } else {
                binding.topBar.animate().alpha(0f).setDuration(CONTROLS_FADE_DURATION).start()
                binding.bottomControls.animate().alpha(0f)
                    .setDuration(CONTROLS_FADE_DURATION).setListener(listener).start()
            }
        }
    }

    // Fade out unlock button
    private val fadeRunnable2 = object : Runnable {
        override fun run() {
            val animationToken = activityUiGate.captureUiToken() ?: return
            val listener = object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (activityUiGate.isCurrent(animationToken))
                        binding.unlockBtn.visibility = View.GONE
                }
            }
            binding.unlockBtn.animate().alpha(0f).setDuration(CONTROLS_FADE_DURATION).setListener(listener)
        }
    }

    // Fade out gesture text
    private val fadeRunnable3 = object : Runnable {
        // okay this doesn't actually fade...
        override fun run() {
            if (!activityUiGate.allowsUi()) return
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
    private var newIntentReplace = false

    private var smoothSeekGesture = false
    /* * */

    @SuppressLint("ClickableViewAccessibility")
    private fun initListeners() {
        with (binding) {
            prevBtn.setOnClickListener { playlistPrev() }
            nextBtn.setOnClickListener { playlistNext() }
            playBtn.setOnClickListener { requestPlaybackPause() }
            backBtn.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
            speedChip.setOnClickListener { openSpeedPanel() }
            playlistBtn.setOnClickListener { openPlaylistMenu(pauseForDialog()) }
            overflowBtn.setOnClickListener { openPlayerOverflowMenu() }
            deleteBtn.setOnClickListener { showDeleteConfirmDialog() }
            unlockBtn.setOnClickListener { unlockUI() }

            prevBtn.setOnLongClickListener { openPlaylistMenu(pauseForDialog()); true }
            nextBtn.setOnLongClickListener { openPlaylistMenu(pauseForDialog()); true }

            playbackSeekbar.setOnSeekBarChangeListener(seekBarChangeListener)
            playbackSeekbar.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_CANCEL) seekBarCancelled = true
                false
            }
        }

        player.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_CANCEL &&
                timelineGestureLock.owner == GestureLockOwner.VIDEO
            ) {
                return@setOnTouchListener dispatchVideoTouch(e)
            }
            if (deleteBusy) return@setOnTouchListener true
            if (lockedUI) return@setOnTouchListener false
            if (userIsOperatingTimeline || !timelineGestureLock.allowsVideoGestures()) {
                return@setOnTouchListener false
            }
            dispatchVideoTouch(e)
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

    private var didApplyStartupStats = false
    private val playbackRequests = PlaybackRequestLifecycle()
    private var appendFailureInbox: AppendFailureInbox? = null

    private data class PendingPlayback(
        val request: ParsedPlaybackRequest,
        val initial: Boolean,
        val intent: Intent?,
        val owner: PlaybackRequestLifecycle.Request,
        val append: Boolean = false,
        val restoredQueue: SavedPlaybackQueue? = null,
    )

    private data class SavedPlaybackQueue(
        val files: ArrayList<String>,
        val index: Int,
        val paused: Boolean,
        val positionMs: Long?,
    ) {
        val currentPath get() = files[index]
    }

    private val restoredQueueStart = AtomicReference<SavedPlaybackQueue?>()

    @Volatile
    private var pendingPlayback: PendingPlayback? = null
    private var ownsPlayer = false
    private var playerReady = false
    private var hasSubmittedPlayback = false
    private var playerInitialization: Job? = null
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

        val restored = readSavedPlayback(icicle)
        val playbackRequest = restored?.request ?: parsePlaybackRequest(intent)
        if (playbackRequest == null) {
            Log.e(TAG, "No file given, exiting")
            showToast(getString(R.string.error_no_file))
            finishWithResult(RESULT_CANCELED)
            return
        }

        val pending = restored ?: PendingPlayback(playbackRequest, initial = true, intent,
            owner = newPlaybackRequest(intent, icicle))
        selectPlaybackRequest(pending.owner, icicle.takeIf { restored != null })
        pendingPlayback = pending
        initTrackPreference()
        playerActivityOwner.acquire(activePlaybackOwnerId) {
            ownsPlayer = true
            player.addObserver(this)
            playerInitialization = lifecycleScope.launch {
                player.initialize(
                    filesDir.path,
                    cacheDir.path,
                    playlistStartIndex = pendingPlayback?.request?.playlistStartIndex,
                    instanceOwnerId = activePlaybackOwnerId,
                )
                mediaSession = initMediaSession()
                updateMediaSession()
                with (BackgroundPlaybackService) {
                    mediaToken = mediaSession?.sessionToken
                    thumbnailChanged = { updateMediaSession() }
                }

                audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val audioSessionId = audioManager!!.generateAudioSessionId()
                if (audioSessionId != AudioManager.ERROR)
                    player.setAudioSessionId(audioSessionId)
                else
                    Log.w(TAG, "AudioManager.generateAudioSessionId() returned error")

                volumeControlStream = STREAM_TYPE
                playerReady = true
                activeNotificationPlayer = this@MPVActivity
                consumePendingPlayback()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        savePlaybackState(outState)
        if (outState.getString(STATE_PLAYBACK_ITEM) != null) {
            appendFailureInbox?.save()?.let { outState.putString(STATE_APPEND_FAILURE_TICKET, it) }
        }
        playbackRequests.result()?.let { result ->
            PlaybackFailureNotice.save(result.request.notice, outState)
            outState.putBoolean(STATE_PLAYBACK_DELETED, result.deleted)
        }
    }

    private fun readSavedPlayback(state: Bundle?): PendingPlayback? {
        val item = state?.getString(STATE_PLAYBACK_ITEM) ?: return null
        val index = state.getInt(STATE_PLAYBACK_INDEX, -1)
        val files = state.getStringArrayList(STATE_PLAYBACK_QUEUE)
        val position = state.getLong(STATE_PLAYBACK_POSITION_MS, -1L).takeIf { it >= 0L }
        val queue = if (files != null && files.getOrNull(index) == item) {
            SavedPlaybackQueue(files, index, state.getBoolean(STATE_PLAYBACK_PAUSED), position)
        } else {
            null
        }
        val startingIndex = index.takeIf { it >= 0 && queue == null }
        return PendingPlayback(ParsedPlaybackRequest(item, startingIndex, position.takeIf { queue == null }), initial = true,
            intent = null, owner = newPlaybackRequest(intent, state), restoredQueue = queue)
    }

    private fun savePlaybackState(outState: Bundle) {
        val pending = pendingPlayback
        val queue = pending?.restoredQueue ?: if (pending == null && playerReady) {
            restoredQueueStart.get() ?: capturePlaybackQueue()
        } else {
            null
        }
        if (queue != null) {
            outState.putString(STATE_PLAYBACK_ITEM, queue.currentPath)
            outState.putInt(STATE_PLAYBACK_INDEX, queue.index)
            outState.putStringArrayList(STATE_PLAYBACK_QUEUE, queue.files)
            outState.putBoolean(STATE_PLAYBACK_PAUSED, queue.paused)
            queue.positionMs?.let { outState.putLong(STATE_PLAYBACK_POSITION_MS, it) }
        } else {
            outState.putString(STATE_PLAYBACK_ITEM, pending?.request?.filepath ?: currentFilepath)
            pending?.request?.playlistStartIndex?.let { outState.putInt(STATE_PLAYBACK_INDEX, it) }
            pending?.request?.startPositionMs?.let { outState.putLong(STATE_PLAYBACK_POSITION_MS, it) }
        }
    }

    private fun capturePlaybackQueue(): SavedPlaybackQueue? = synchronized(nativePlaybackCommandLock) {
        val generation = playbackCommandGeneration.get()
        val media = currentPlaybackMedia()
        val attempt = playbackRequests.playing()
        val index = MPVLib.getPropertyInt("playlist-playing-pos") ?: return null
        val entryId = nativePlayingEntryId()
        val epoch = MPVLib.playbackEntryEpoch()
        val playlist = runCatching { player.loadPlaylist() }.getOrNull() ?: return null
        val item = playlist.getOrNull(index) ?: return null
        if (entryId != null && item.entryId != entryId) return null
        val livePaused = player.paused ?: psc.pause
        val owned = ownsNativePlayback(attempt)
        val paused = if (owned || attempt == null) playbackIntent.pausedForSave(media, livePaused) else livePaused
        val snapshot = if (owned) capturePosition(attempt) else null
        val position = snapshot?.takeIf { it.sample.positionMs > 0L || it.userConfirmed }?.sample?.positionMs
        if (generation != playbackCommandGeneration.get() || media != currentPlaybackMedia() ||
            index != MPVLib.getPropertyInt("playlist-playing-pos") ||
            entryId != nativePlayingEntryId() || epoch != MPVLib.playbackEntryEpoch()
        ) return null
        SavedPlaybackQueue(playlist.mapTo(ArrayList()) { it.filename }, index, paused, position)
    }

    private fun newPlaybackRequest(source: Intent, state: Bundle? = null): PlaybackRequestLifecycle.Request =
        PlaybackRequestLifecycle.Request(source, PlaybackFailureNotice.fromLaunch(source, state)).apply {
            if (state?.getBoolean(STATE_PLAYBACK_DELETED) == true) playbackRequests.recordDeletion(this)
        }

    private fun selectPlaybackRequest(
        request: PlaybackRequestLifecycle.Request,
        savedPlayback: Bundle? = null,
    ): Boolean {
        if (!playbackRequests.select(request)) return false
        appendFailureInbox = AppendFailureInbox.open(
            taskId, activePlaybackOwnerId, savedPlayback?.getString(STATE_APPEND_FAILURE_TICKET),
        )
        publishPlaybackRequest(request)
        return true
    }

    private fun publishPlaybackRequest(request: PlaybackRequestLifecycle.Request) {
        request.source?.let(::setIntent)
        if (request.notice != null) PlaybackFailureNotice.activate(request.notice)
    }

    private fun finishPlayback(
        includeTimePos: Boolean = false,
        requestResult: PlaybackRequestLifecycle.Result? = playbackRequests.result(),
    ) {
        val outcome = requestResult?.outcome
        finishWithResult(if (outcome?.played == true) RESULT_OK else RESULT_CANCELED,
            includeTimePos, requestResult) { result ->
            outcome?.endReason?.let { result.putExtra(EXTRA_END_FILE_REASON, it) }
        }
    }

    private fun finishWithResult(
        code: Int,
        includeTimePos: Boolean = false,
        requestResult: PlaybackRequestLifecycle.Result? = playbackRequests.result(),
        extras: (Intent) -> Unit = {},
    ) {
        // Refer to http://mpv-android.github.io/mpv-android/intent.html
        if (isFinishing) return
        var finalPosition: PlaybackPositionLedger.Sample? = null
        val closed = synchronized(nativePlaybackCommandLock) {
            playbackRequests.claimClose(requestResult?.request) {
                if (playerReady) {
                    val attempt = playbackRequests.playing()
                    val snapshot = capturePosition(attempt)
                    finalPosition = snapshot?.sample
                    saveHistoryCheckpoint(attempt, snapshot, periodic = false)
                }
            }
        }
        if (!closed) return
        appendFailureInbox?.detach(finishing = true)
        val source = requestResult?.request?.source ?: intent
        val result = Intent(RESULT_INTENT)
        result.data = if (source.data?.scheme == "file") null else source.data
        if (requestResult?.deleted == true) result.putExtra(EXTRA_MEDIA_DELETED, true)
        if (includeTimePos) {
            result.putExtra("position", (finalPosition?.positionMs ?: psc.position).toInt())
            result.putExtra("duration", (finalPosition?.durationMs ?: psc.duration).toInt())
        }
        extras(result)
        setResult(code, result)
        BrowserReturnPolicy.from(source)?.let { target ->
            startActivity(PlaybackFailureNotice.tagBrowserReturn(
                requestResult?.request?.notice, BrowserReturnPolicy.intent(this, target),
            ))
        }
        finish()
    }

    private fun destroyPlayerAfterMpvCommandsDrain(timelineToRelease: TimelineController?) {
        val initialization = playerInitialization
        initialization?.cancel()
        player.removeObserver(this)
        CoroutineScope(Dispatchers.Main.immediate).launch {
            initialization?.join()
            val drained = withContext(Dispatchers.IO) {
                timelineToRelease?.releaseAndWait()
                `is`.xyz.mpv.timeline.MpvCommandGate.awaitIdle(Long.MAX_VALUE)
            }
            if (!drained) {
                Log.e(TAG, "mpv command queue failed to drain; player remains owned")
                return@launch
            }
            player.destroy()
            playerActivityOwner.release(activePlaybackOwnerId)
        }
    }

    override fun onDestroy() {
        Log.v(TAG, "Exiting.")

        // Suppress any further callbacks
        finishLongPressSpeed()
        activityUiGate.onDestroy()
        playbackIntent.destroy()
        playbackRequests.close()
        appendFailureInbox?.detach(isFinishing)
        playerActivityOwner.cancelWaiting(activePlaybackOwnerId)
        pendingPlayback = null
        if (ownsPlayer) {
            activeNotificationPlayer = null
            invalidateMpvMediaGeneration()
            player.clearPendingPlayback()
        }
        suspendControlPresentation()
        historySwitchToken.incrementAndGet()
        deleteTimeoutRunnable?.let(deleteHandler::removeCallbacks)
        deleteTimeoutRunnable = null
        pendingPlaylistStartRetry?.let(eventUiHandler::removeCallbacks)
        pendingPlaylistStartRetry = null
        deleteCoordinator.destroy()
        checkpointController.destroy()
        cancelUnusedHistoryQuery()
        // Finish already queued writes, including checkpoints that still need their bookmark read.
        if (historyDeleteRequested) historyWork.cancel() else historyWork.complete()
        trackPrefSession.destroy()
        eventUiHandler.removeCallbacksAndMessages(null)
        fadeHandler.removeCallbacksAndMessages(null)
        val timelineToRelease = timelineController
        timelineController = null
        timelineToRelease?.release()
        // H2-1 修复：双保险，onDestroy 也清理长按倍速调度
        longPressHandler.removeCallbacks(longPressRunnable)
        // V1.6 取消未完成的外挂字幕扫描
        trackPrefScanJob?.cancel()
        trackPrefScanJob = null
        if (ownsPlayer) MPVLib.smbSetActivePlayPath(activePlaybackOwnerId, null)

        if (becomingNoisyReceiverRegistered) {
            unregisterReceiver(becomingNoisyReceiver)
            becomingNoisyReceiverRegistered = false
        }

        if (ownsPlayer) {
            with (BackgroundPlaybackService) {
                mediaToken = null
                thumbnailChanged = null
            }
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

        if (ownsPlayer) {
            stopServiceRunnable.run()
            destroyPlayerAfterMpvCommandsDrain(timelineToRelease)
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent?) {
        Log.v(TAG, "onNewIntent($intent)")
        super.onNewIntent(intent)

        if (deleteBusy || intent == null || isFinishing || !playbackRequests.acceptsPlayback()) return
        val playbackRequest = parsePlaybackRequest(intent) ?: return
        val initial = !hasSubmittedPlayback
        val append = !intent.getBooleanExtra(EXTRA_FOREGROUND_PLAYBACK_REQUEST, false) &&
            !initial && activityUiGate.isBackground() && didResumeBackgroundPlayback && !newIntentReplace
        val request = newPlaybackRequest(intent)
        val selectionChanges = !append || playbackRequests.selected() == null
        if (selectionChanges) {
            if (playerReady) flushHistoryCheckpoint()
            if (!selectPlaybackRequest(request)) return
            beginPendingPlaylistStart(null)
            restoredQueueStart.set(null)
        }
        pendingPlayback = PendingPlayback(playbackRequest, initial, intent, request, append)
        if (!playerReady) return
        player.clearPendingPlayback()
        if (selectionChanges) {
            invalidateMpvMediaGeneration()
        }
        consumePendingPlayback()
    }

    private fun consumePendingPlayback() {
        val pending = pendingPlayback ?: return
        val play = {
            if (pendingPlayback === pending && !activityUiGate.isDestroyed() && !deleteBusy &&
                playbackRequests.acceptsPlayback()
            ) {
                pendingPlayback = null
                submitPlayback(pending)
            }
        }
        // An already running background session can accept its next file without a Surface.
        if (!pending.initial && activityUiGate.isBackground() && didResumeBackgroundPlayback) {
            play()
        } else {
            player.whenSurfaceAttached(play)
        }
    }

    private fun submitPlayback(pending: PendingPlayback) {
        val playbackRequest = pending.request
        val restoredQueue = pending.restoredQueue
        if (restoredQueue != null) {
            hasSubmittedPlayback = true
            beginPendingPlaylistStart(null)
            restoredQueueStart.set(restoredQueue)
            currentFilepath = restoredQueue.currentPath
            player.paused = restoredQueue.paused
            restoredQueue.files.forEachIndexed { index, path ->
                val start = restoredQueue.positionMs.takeIf { index == restoredQueue.index }
                if (!loadRequestEntry(pending.owner, path, "append", startPositionMs = start)) return
            }
            MPVLib.command(arrayOf("playlist-play-index", restoredQueue.index.toString()))
            return
        }
        val filepath = playbackRequest.filepath
        val startPosition = playbackRequest.startPositionMs
        hasSubmittedPlayback = true
        if (pending.initial) {
            if (pending.intent?.action == Intent.ACTION_VIEW) parseIntentExtras(pending.intent.extras)
            currentFilepath = filepath
            MPVLib.smbSetActivePlayPath(activePlaybackOwnerId, filepath)
            timelineController?.setPlaybackUri(filepath)
        }
        val foregroundRequest = pending.intent?.getBooleanExtra(EXTRA_FOREGROUND_PLAYBACK_REQUEST, false) == true
        if (!pending.append) beginPendingPlaylistStart(playbackRequest.playlistStartIndex)
        if (pending.append) {
            val appended = loadRequestEntry(
                pending.owner, filepath, "append", failure = PlaybackFailureNotice.Phase.APPEND,
                startPositionMs = startPosition,
            )
            if (!appended) return
            showToast(getString(R.string.notice_file_appended))
            if (activityUiGate.isBackground() && didResumeBackgroundPlayback) moveTaskToBack(true)
        } else if (foregroundRequest && !pending.initial) {
            MPVLib.command(arrayOf("playlist-clear"))
            MPVLib.setPropertyString("playlist-start", playbackRequest.playlistStartIndex?.toString() ?: "auto")
            if (!loadRequestEntry(pending.owner, filepath, "replace", startPositionMs = startPosition)) return
            showToast(getString(R.string.notice_file_play))
        } else if (activityUiGate.isBackground() && didResumeBackgroundPlayback && !pending.initial) {
            if (!loadRequestEntry(pending.owner, filepath, "replace", startPositionMs = startPosition)) return
            showToast(getString(R.string.notice_file_play))
            moveTaskToBack(true)
        } else {
            MPVLib.setPropertyString("playlist-start", playbackRequest.playlistStartIndex?.toString() ?: "auto")
            loadRequestEntry(pending.owner, filepath, startPositionMs = startPosition)
        }
    }

    private fun loadRequestEntry(
        owner: PlaybackRequestLifecycle.Request,
        vararg args: String,
        failure: PlaybackFailureNotice.Phase? = PlaybackFailureNotice.Phase.OPENING,
        startPositionMs: Long? = null,
    ): Boolean {
        val submission = synchronized(nativePlaybackCommandLock) {
            playbackRequests.submit(owner, replacing = args.getOrNull(1) != "append") {
                val command = if (startPositionMs == null) args else arrayOf(
                    args[0], args.getOrNull(1) ?: "replace", "-1", "start=${startPositionMs / 1000.0}",
                )
                val entryId = MPVLib.loadFileWithEntryId(command)
                if (entryId > 0 && startPositionMs != null) {
                    owner.redirectedStartEntries.clear()
                    owner.explicitStart = PlaybackRequestLifecycle.ExplicitStart(entryId, startPositionMs)
                }
                entryId
            }
        }
        if (submission == PlaybackRequestLifecycle.Submission.REJECTED) {
            when {
                failure == PlaybackFailureNotice.Phase.APPEND -> {
                    appendFailureInbox?.recordRejection()
                    showPendingPlaybackFailure()
                }
                failure != null && playbackRequests.selected() === owner -> owner.notice?.let {
                    PlaybackFailureNotice.post(it, failure, ::showPendingPlaybackFailure)
                }
            }
        }
        return submission == PlaybackRequestLifecycle.Submission.ACCEPTED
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

    private fun leavePlaybackPresentation(mayPlayInBackground: Boolean) {
        val observedPaused = if (playerReady) player.paused ?: psc.pause else psc.pause
        val command = playbackIntent.enterBackground(
            currentPlaybackMedia(), observedPaused, mayPlayInBackground,
        )
        timelineController?.onHostPresentationPaused()
        activityUiGate.onPause()
        applyPlaybackIntent(command)
        resetVideoGesture()
    }

    override fun onPause() {
        val inMultiWindow = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            (isInMultiWindowMode || isInPictureInPictureMode)
        val shouldBackground = playerReady && (inMultiWindow || shouldBackground())
        if (playerReady) finishLongPressSpeed()
        leavePlaybackPresentation(shouldBackground)
        if (!playerReady) {
            super.onPause()
            return
        }
        if (inMultiWindow) {
            Log.v(TAG, "Going into multi-window mode")
            pausedForMultiWindow = true
            suspendControlPresentation()
            fadeHandler.removeCallbacksAndMessages(null)
            longPressHandler.removeCallbacks(longPressRunnable)
            super.onPause()
            return
        }

        onPauseImpl(shouldBackground)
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

    private fun onPauseImpl(shouldBackground: Boolean) {
        if (shouldBackground)
            BackgroundPlaybackService.grabThumbnail()
        else
            BackgroundPlaybackService.thumbnail = null
        // media session uses the same thumbnail
        updateMediaSession()

        suspendControlPresentation()
        fadeHandler.removeCallbacksAndMessages(null)
        // H2-1 修复：清理长按倍速调度，避免退后台后 500ms 内仍触发 onPropertyChange(LongPressSpeed)
        longPressHandler.removeCallbacks(longPressRunnable)
        if (isFinishing) {
            savePosition()
            historyExitRequested = true
            flushHistoryCheckpoint()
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
                leavePlaybackPresentation(mayPlayInBackground = false)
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
        timelineController?.onHostPresentationResumed()
        val observedPaused = if (playerReady) player.paused ?: psc.pause else psc.pause
        applyPlaybackIntent(playbackIntent.enterForeground(currentPlaybackMedia(), observedPaused))
        if (!playerReady) {
            activityUiGate.onResume()
            showPendingPlaybackFailure()
            super.onResume()
            return
        }
        if (pausedForMultiWindow) {
            pausedForMultiWindow = false
            activityUiGate.onResume()
            showPendingPlaybackFailure()
            if (lockedUI && !isInPictureInPictureMode && !activityIsStopped) unlockUI()
            pendingDeleteSuccess?.let { effect ->
                pendingDeleteSuccess = null
                completeDeleteSuccess(effect)
            }
            refreshUi()
            setDeleteBusy(deleteBusy)
            if (deleteBusy) {
                binding.deleteBtn.visibility = View.GONE
            } else if (currentFilepath == null) {
                deleteTarget = null
                timelineController?.setPlaybackUri(null)
                binding.deleteBtn.visibility = View.GONE
            } else {
                timelineController?.setPlaybackUri(currentFilepath)
                currentFilepath?.let(::refreshDeleteCapability)
            }
            restoreControlPresentation()
            super.onResume()
            return
        }
        // If we weren't actually in the background (e.g. multi window mode), don't reinitialize stuff
        if (!activityUiGate.isBackground()) {
            showPendingPlaybackFailure()
            super.onResume()
            return
        }

        activityUiGate.onResume()
        showPendingPlaybackFailure()

        if (lockedUI && !isInPictureInPictureMode) { // precaution
            Log.w(TAG, "resumed with locked UI, unlocking")
            unlockUI()
        }

        // Init controls to be hidden and view fullscreen
        controlsDisplayRequested = false
        suspendControlPresentation()
        hideControls()
        readSettings()

        // stop background service with a delay
        stopServiceHandler.removeCallbacks(stopServiceRunnable)
        stopServiceHandler.postDelayed(stopServiceRunnable, 1000L)

        pendingDeleteSuccess?.let { effect ->
            pendingDeleteSuccess = null
            completeDeleteSuccess(effect)
            super.onResume()
            return
        }

        refreshUi()
        setDeleteBusy(deleteBusy)
        if (deleteBusy) {
            binding.deleteBtn.visibility = View.GONE
        } else if (currentFilepath == null) {
            deleteTarget = null
            binding.deleteBtn.visibility = View.GONE
        } else {
            timelineController?.setPlaybackUri(currentFilepath)
            currentFilepath?.let(::refreshDeleteCapability)
        }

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

    // V1.7-A：开始一个新的媒体历史代次；查询结果回调必须经过代次校验。
    private fun beginHistorySession(uri: String) {
        val attempt = playbackRequests.playing()?.takeIf { it.admitted }
        historyAttempt = null
        val restoringDelete = deleteRecoverySnapshot != null
        cancelUnusedHistoryQuery()
        historyExitRequested = false
        historyDeleteRequested = restoringDelete
        val restored = restoredQueueStart.getAndSet(null)
        historyResumeSuppressed = restoringDelete || (restored?.currentPath == uri && restored.positionMs != null) ||
            attempt?.explicitStart != null
        recoveryWriteFenceGeneration = 0L
        recoveryWriteFencePositionMs = 0L
        pendingHistory = null
        historyQueryFinished = false
        historyQueryRetryAfterMs = Long.MAX_VALUE
        historyResumeNeedsPosition = false
        historyFileLoaded = false
        val generation = checkpointController.startMedia(uri, SystemClock.elapsedRealtime())
        historyGeneration = generation
        if (attempt != null) synchronized(historyWriteLock) {
            historyWritePermits[attempt] = uriForStorageAndOrigin(uri)
        }
        historyAttempt = attempt
        queryHistory(generation, uri)
    }

    private fun queryHistory(generation: Long, uri: String) {
        val storageUri = uriForStorageAndOrigin(uri)
        val previousWrite = synchronized(historyWriteLock) { historyWritesByUri[storageUri] }
        val read = HistoryRead().also { historyRead = it }
        historyQueryJob = historyScope.launch {
            val result = try {
                previousWrite?.join()
                Result.success(try {
                    recentPlaybackRecorder.getByUri(storageUri)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    Log.w(TAG, "retrying recent history lookup")
                    recentPlaybackRecorder.getByUri(storageUri)
                })
            } catch (e: CancellationException) {
                read.result.cancel(e)
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "recent history query failed: ${e.message}")
                Result.failure(e)
            }
            synchronized(historyWriteLock) {
                read.waitingWrite?.takeIf { it.previousWrite === historyWriteJob }?.let { historyWriteJob = it.write }
                read.result.complete(result)
            }
            if (result.isFailure) {
                eventUiHandler.post {
                    if (isHistoryCurrent(generation, uri)) {
                        historyQueryRetryAfterMs = SystemClock.elapsedRealtime() + HISTORY_READ_RETRY_DELAY_MS
                    }
                }
                return@launch
            }
            eventUiHandler.post {
                if (historyGeneration != generation ||
                    !checkpointController.isCurrent(generation) ||
                    checkpointController.currentUri(generation) != uri
                ) return@post
                pendingHistory = result.getOrNull()
                historyQueryFinished = true
                // 删除恢复中保留当前媒体查询结果，但不能在封锁期间发起 seek。
                if (isHistoryCurrent(generation, uri)) applyHistoryResumeIfReady()
            }
        }
    }

    private fun cancelUnusedHistoryQuery() = synchronized(historyWriteLock) {
        if (historyRead?.waitingWrite == null) historyQueryJob?.cancel()
    }

    private fun retryHistoryQuery(generation: Long) = synchronized(playbackRequests) {
        if (SystemClock.elapsedRealtime() < historyQueryRetryAfterMs || !isHistoryCurrent(generation)) return
        val uri = checkpointController.currentUri(generation) ?: return
        historyQueryRetryAfterMs = Long.MAX_VALUE
        queryHistory(generation, uri)
    }

    private fun historyGenerationFor(attempt: PlaybackRequestLifecycle.Attempt?): Long? {
        val generation = historyGeneration
        return generation.takeIf { attempt != null && historyAttempt === attempt }
    }

    private fun isHistoryCurrent(generation: Long, uri: String? = null): Boolean {
        if (activityUiGate.isDestroyed()) return false
        if (historyGenerationFor(playbackRequests.playing()) != generation || historyDeleteRequested) return false
        if (!checkpointController.isCurrent(generation)) return false
        return uri == null || checkpointController.currentUri(generation) == uri
    }

    private fun applyHistoryResumeIfReady() {
        if (pendingPlayback != null || historyResumeSuppressed || !historyFileLoaded || !historyQueryFinished) return
        val generation = historyGeneration
        val uri = checkpointController.currentUri(generation) ?: return
        val attempt = historyAttempt ?: return
        val saved = pendingHistory ?: return
        val command = captureMpvCommand {
            synchronized(nativePlaybackCommandLock) {
                if (pendingPlayback != null || historyResumeSuppressed || !isHistoryCurrent(generation, uri) ||
                    !ownsNativePlayback(attempt) || !attempt.position.mayResume()
                ) return@synchronized
                val live = readNativePosition(attempt)
                val position = attempt.position.snapshot(live?.sample, live?.seeking == true)?.sample?.positionMs
                if (position != null && position >= saved.position) {
                    historyResumeSuppressed = true
                    return@synchronized
                }
                if (live == null || live.seeking) {
                    historyResumeNeedsPosition = true
                    return@synchronized
                }
                historyResumeNeedsPosition = false
                val observedDuration = psc.duration.takeIf { it > 0L }
                val nativeDuration = liveDurationMs()
                val duration = if (observedDuration != null && nativeDuration != null) {
                    minOf(observedDuration, nativeDuration)
                } else {
                    observedDuration ?: nativeDuration ?: saved.duration
                }
                val action = checkpointController.onLoaded(generation, saved.position, duration)
                    as? PlaybackCheckpointController.Action.ResumeAt ?: return@synchronized
                val seek = arrayOf("seek", (action.positionMs / 1000.0).toString(), "absolute+exact")
                if (MPVLib.seekForEntry(attempt.entryId, attempt.entryEpoch, seek, 0L) < 0) {
                    checkpointController.onResumeRejected(generation)
                }
            }
        } ?: return
        MpvCommandGate.execute(command)
    }

    private suspend fun writeHistoryAction(uri: String, action: PlaybackCheckpointController.Action): Boolean = try {
        when (action) {
            is PlaybackCheckpointController.Action.Write -> {
                val success = recentPlaybackRecorder.checkpoint(uriForStorageAndOrigin(uri), action.positionMs, action.durationMs)
                logHistoryWrite("checkpoint", action.generation, action.positionMs, action.durationMs, success)
                success
            }
            is PlaybackCheckpointController.Action.Completed -> {
                val success = recentPlaybackRecorder.markCompleted(uriForStorageAndOrigin(uri), action.durationMs)
                logHistoryWrite("completed", action.generation, action.durationMs, action.durationMs, success)
                success
            }
            is PlaybackCheckpointController.Action.ResumeAt -> false
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        Log.w(TAG, "recent history write failed")
        false
    }

    private fun logHistoryWrite(
        action: String,
        generation: Long,
        positionMs: Long,
        durationMs: Long,
        success: Boolean,
    ) {
        // 不记录 URI，避免 SMB 凭据或用户路径进入日志。
        val message = "event=history_write status=${if (success) "ok" else "failed"} " +
            "action=$action generation=$generation positionMs=$positionMs durationMs=$durationMs"
        if (success) Log.d(TAG, message) else Log.w(TAG, message)
    }

    private fun enqueueHistoryAction(
        action: PlaybackCheckpointController.Action?,
        waitingFor: HistoryRead? = null,
        fileLoaded: Boolean = historyFileLoaded,
    ): Job? {
        if (action == null) return null
        val generation = when (action) {
            is PlaybackCheckpointController.Action.Write -> action.generation
            is PlaybackCheckpointController.Action.ResumeAt -> action.generation
            is PlaybackCheckpointController.Action.Completed -> action.generation
        }
        val uri = checkpointController.currentUri(generation) ?: return null
        val attempt = historyAttempt ?: return null
        if (historyGenerationFor(attempt) != generation) return null
        val storageUri = uriForStorageAndOrigin(uri)
        return synchronized(historyWriteLock) {
            if (historyWritePermits[attempt] != storageUri) return null
            val previous = historyWriteJob
            val previousForUri = historyWritesByUri[storageUri]
            historyScope.launch {
                var saved = false
                try {
                    previous?.join()
                    if (previousForUri !== previous) previousForUri?.join()
                    if (waitingFor != null && action is PlaybackCheckpointController.Action.Write) {
                        val result = waitingFor.result.await()
                        if (result.isFailure || !bookmarkAllowsCheckpoint(
                                action.positionMs, action.durationMs, result.getOrNull(), fileLoaded,
                            )
                        ) return@launch
                    }
                    // A new entry can start before this write completes. Keep the captured URI.
                    if (historyDeleteRequested && generation == historyGeneration) return@launch
                    saved = writeHistoryAction(uri, action)
                    if (!saved && !(historyDeleteRequested && generation == historyGeneration)) {
                        saved = writeHistoryAction(uri, action)
                    }
                } finally {
                    if (action is PlaybackCheckpointController.Action.Write) {
                        checkpointController.onWriteFinished(action, saved)
                    }
                }
            }.also { write ->
                if (waitingFor == null || waitingFor.result.isCompleted) {
                    historyWriteJob = write
                } else {
                    waitingFor.waitingWrite = WaitingCheckpoint(previous, write)
                }
                trackHistoryMutation(storageUri, write)
            }
        }
    }

    // Called with historyWriteLock held so writers, lookups and deletes see the same URI order.
    private fun trackHistoryMutation(storageUri: String, mutation: Job) {
        historyWritesByUri[storageUri] = mutation
        mutation.invokeOnCompletion {
            synchronized(historyWriteLock) {
                if (historyWritesByUri[storageUri] === mutation) historyWritesByUri.remove(storageUri)
            }
        }
    }

    private suspend fun deleteHistoryForUri(uri: String): Boolean {
        val storageUri = uriForStorageAndOrigin(uri)
        val mutation = CompletableDeferred<Unit>()
        val previous = synchronized(historyWriteLock) {
            // The file is gone. Older attempts may finish queued writes, but cannot queue new ones.
            historyWritePermits.values.removeAll { it == storageUri }
            historyWritesByUri[storageUri].also { trackHistoryMutation(storageUri, mutation) }
        }
        try {
            previous?.join()
            return recentPlaybackRecorder.deleteByUri(storageUri)
        } finally {
            mutation.complete(Unit)
        }
    }

    private fun canWriteHistory(snapshot: PlaybackPositionLedger.Snapshot): Boolean {
        if (historyDeleteRequested) return false
        if (snapshot.userConfirmed) return true
        if (!historyQueryFinished) return false
        if (historyResumeSuppressed) return true
        val sample = snapshot.sample
        return bookmarkAllowsCheckpoint(sample.positionMs, sample.durationMs, pendingHistory, historyFileLoaded)
    }

    private fun bookmarkAllowsCheckpoint(positionMs: Long, durationMs: Long, saved: RecentEntity?, fileLoaded: Boolean): Boolean {
        if (saved == null) return true
        if (!fileLoaded || (positionMs == 0L && saved.position > 0L)) return false
        val duration = durationMs.takeIf { it > 0L } ?: saved.duration
        val resume = PlaybackResumePolicy.decide(saved.position, duration) as? PlaybackResumePolicy.Decision.ResumeAt
            ?: return true
        return positionMs >= resume.positionMs - 1_000L
    }

    private data class NativePosition(val sample: PlaybackPositionLedger.Sample, val seeking: Boolean)

    private fun liveDurationMs(): Long? = MPVLib.getPropertyDouble("duration")
        ?.takeIf { it.isFinite() && it > 0.0 }?.let { (it * 1_000.0).roundToLong() }

    private fun readNativePosition(attempt: PlaybackRequestLifecycle.Attempt): NativePosition? {
        if (!ownsNativePlayback(attempt)) return null
        val seeking = MPVLib.getPropertyBoolean("seeking") == true
        val position = player.timePos?.takeIf { it.isFinite() && it >= 0.0 }
            ?.let { (it * 1_000.0).roundToLong() }
        val duration = liveDurationMs()
        val stillSeeking = MPVLib.getPropertyBoolean("seeking") == true
        if (!ownsNativePlayback(attempt)) return null
        duration?.let(attempt.position::rememberNativeDuration)
        return position?.let {
            NativePosition(PlaybackPositionLedger.Sample(it, duration ?: psc.duration), seeking || stillSeeking)
        }
    }

    private fun capturePosition(
        attempt: PlaybackRequestLifecycle.Attempt?,
        restarted: Boolean = false,
        progressNotification: Boolean = false,
    ): PlaybackPositionLedger.Snapshot? {
        if (attempt == null || !ownsNativePlayback(attempt)) return null
        val live = readNativePosition(attempt)
        if (progressNotification && attempt.position.awaitsPlaybackProgress()) {
            attempt.position.observePlaybackProgress(live?.sample, live?.seeking == true, !(player.paused ?: psc.pause))
        }
        return attempt.position.snapshot(live?.sample, live?.seeking == true, restarted)
    }

    private fun saveHistoryCheckpoint(
        attempt: PlaybackRequestLifecycle.Attempt?,
        snapshot: PlaybackPositionLedger.Snapshot?,
        periodic: Boolean,
    ): Job? {
        val generation = historyGenerationFor(attempt) ?: return null
        retryHistoryQuery(generation)
        if (snapshot == null || !isHistoryCurrent(generation) || !ownsNativePlayback(attempt) ||
            (attempt?.explicitStart?.requiresSeek == true && !historyFileLoaded) ||
            !releaseRecoveryWriteFenceIfReady(generation, snapshot)
        ) return null
        val sample = snapshot.sample
        val waitingFor = historyRead?.takeIf {
            !historyDeleteRequested && !historyQueryFinished && !snapshot.userConfirmed && sample.positionMs > 0L
        }
        if (waitingFor == null && !canWriteHistory(snapshot)) return null
        val now = SystemClock.elapsedRealtime()
        val action = if (periodic) {
            checkpointController.onPosition(generation, now, sample.positionMs, sample.durationMs)
        } else {
            checkpointController.onExit(generation, now, sample.positionMs, sample.durationMs)
        }
        val write = enqueueHistoryAction(action, waitingFor)
        // A delayed bookmark lookup must not keep the outgoing item on screen.
        return write.takeIf { waitingFor == null }
    }

    private fun flushHistoryCheckpoint(): Job? = synchronized(nativePlaybackCommandLock) {
        val attempt = playbackRequests.playing()
        saveHistoryCheckpoint(attempt, capturePosition(attempt), periodic = false)
    }

    private fun flushHistoryForSwitch(afterFlush: () -> Unit) {
        val token = historySwitchToken.incrementAndGet()
        val attempt = playbackRequests.playing()
        val generation = historyGenerationFor(attempt)
        val uri = generation?.let(checkpointController::currentUri)
        val write = flushHistoryCheckpoint()
        if (write == null || generation == null || uri == null) {
            afterFlush()
            return
        }
        write.invokeOnCompletion {
            eventUiHandler.post {
                if (!activityUiGate.isDestroyed() &&
                    token == historySwitchToken.get() &&
                    historyGeneration == generation &&
                    checkpointController.currentUri(generation) == uri &&
                    ownsNativePlayback(attempt) &&
                    !deleteBusy
                ) {
                    afterFlush()
                }
            }
        }
    }

    private fun refreshDeleteCapability(uri: String) {
        if (!::binding.isInitialized || !activityUiGate.allowsUi() || deleteBusy) return
        deleteTarget = null
        binding.deleteBtn.visibility = View.GONE
        lifecycleScope.launch {
            val target = resolveDeleteTarget(uri)
            if (currentFilepath != uri || deleteBusy || isFinishing) return@launch
            deleteTarget = target
            postActivityUi {
                if (currentFilepath != uri || deleteBusy || isFinishing) return@postActivityUi
                if (target?.origin?.canDelete == true) {
                    binding.deleteBtn.visibility = View.VISIBLE
                    showControls()
                } else {
                    binding.deleteBtn.visibility = View.GONE
                }
            }
        }
    }

    private fun uriForStorageAndOrigin(uri: String): String =
        if (uri.startsWith("/") && !uri.contains('\u0000')) Uri.fromFile(File(uri)).toString() else uri

    private suspend fun resolveDeleteTarget(uri: String): CurrentDeleteTarget? = withContext(Dispatchers.IO) {
        // 本地路径只在来源和历史存储入口转为 file URI；播放会话仍使用原始路径。
        val normalized = uriForStorageAndOrigin(uri)
        val parsed = when (val result = PlaybackOrigin.parse(normalized)) {
            is PlaybackOrigin.ParseResult.Valid -> result.origin
            is PlaybackOrigin.ParseResult.Invalid -> return@withContext null
        }
        when (parsed.kind) {
            PlaybackOrigin.Kind.SMB -> {
                val rootId = parsed.rootId ?: return@withContext null
                val entity = ManualSmbRootDao(applicationContext).getById(rootId)
                    ?: return@withContext null
                val root = entity.toSmbRoot()
                val repo = SmbRepository(ManualSmbRootDao(applicationContext), KeystoreCrypto)
                val path = parsed.mediaPath ?: return@withContext null
                val stat = repo.stat(root.id, path) ?: return@withContext null
                if (stat.isDirectory) return@withContext null
                CurrentDeleteTarget(
                    origin = parsed,
                    playbackUri = uri,
                    smbRoot = root,
                    smbDeletePlan = RecycleBinManager(repo).planDelete(root, path, stat.isDirectory),
                )
            }
            PlaybackOrigin.Kind.FILE -> {
                val path = parsed.mediaPath ?: return@withContext null
                val file = File(path)
                when (val checked = PlaybackOrigin.parse(
                    normalized,
                    PlaybackOrigin.DeleteAccess(
                        fileExists = file.exists(),
                        fileWritable = file.canWrite(),
                        fileIsDirectory = file.isDirectory,
                    ),
                )) {
                    is PlaybackOrigin.ParseResult.Valid -> CurrentDeleteTarget(checked.origin, uri)
                    is PlaybackOrigin.ParseResult.Invalid -> null
                }
            }
            PlaybackOrigin.Kind.CONTENT -> {
                val parent = uri.substringBeforeLast('/').takeIf {
                    it.startsWith("content://") && it != "content:"
                }
                val contentType = try { contentResolver.getType(Uri.parse(uri)) } catch (_: Exception) { null }
                val knownFile = contentType != null && contentType != "vnd.android.document/directory"
                val hasWritePermission = try {
                    val contentUri = Uri.parse(uri)
                    checkUriPermission(
                        contentUri,
                        Process.myPid(),
                        Process.myUid(),
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    ) == PackageManager.PERMISSION_GRANTED ||
                        (intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0
                } catch (_: Exception) {
                    false
                }
                when (val checked = PlaybackOrigin.parse(
                    normalized,
                    PlaybackOrigin.DeleteAccess(
                        contentCanDelete = hasWritePermission && knownFile,
                        contentParentUri = parent,
                        contentIsDirectory = contentType == "vnd.android.document/directory",
                    ),
                )) {
                    is PlaybackOrigin.ParseResult.Valid -> CurrentDeleteTarget(checked.origin, uri)
                    is PlaybackOrigin.ParseResult.Invalid -> null
                }
            }
        }
    }

    private fun showDeleteConfirmDialog() {
        if (!activityUiGate.allowsUi() || deleteBusy) return
        val uri = currentFilepath ?: return
        val attempt = playbackRequests.playing() ?: return
        val cachedTarget = deleteTarget?.takeIf {
            it.playbackUri == uri && it.origin.canDelete
        }
        if (cachedTarget != null) {
            presentDeleteConfirmDialog(cachedTarget)
            return
        }
        lifecycleScope.launch {
            val target = resolveDeleteTarget(uri)
            postActivityUi {
                if (currentFilepath != uri || deleteBusy || playbackRequests.playing() !== attempt) return@postActivityUi
                if (target == null || !target.origin.canDelete) {
                    showToast(getString(R.string.player_delete_permission))
                    return@postActivityUi
                }
                deleteTarget = target
                presentDeleteConfirmDialog(target)
            }
        }
    }

    private fun presentDeleteConfirmDialog(target: CurrentDeleteTarget) {
        if (!activityUiGate.allowsUi()) return
        val attempt = playbackRequests.playing() ?: return
        val modeText = if (target.smbDeletePlan?.mode == `is`.xyz.mpv.trash.DeleteMode.RECYCLABLE) {
            getString(R.string.player_delete_recyclable)
        } else {
            getString(R.string.player_delete_permanent)
        }
        val pathText = if (target.origin.kind == PlaybackOrigin.Kind.SMB) {
            "${target.smbRoot?.share}/${target.origin.mediaPath}"
        } else {
            target.origin.uri
        }
        AlertDialog.Builder(this@MPVActivity)
            .setTitle(R.string.player_delete_confirm_title)
            .setMessage(getString(R.string.player_delete_confirm, target.origin.displayName, pathText, modeText))
            .setPositiveButton(R.string.player_delete) { _, _ -> beginCurrentDelete(target, attempt) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun beginCurrentDelete(target: CurrentDeleteTarget, attempt: PlaybackRequestLifecycle.Attempt) {
        synchronized(nativePlaybackCommandLock) {
            if (deleteBusy) return
            if (currentFilepath != target.playbackUri || !ownsNativePlayback(attempt)) {
                showToast(getString(R.string.player_delete_media_changed))
                return
            }
            val playlistPlan = captureCurrentDeletePlaylistPlan(target.playbackUri)
            val playbackPosition = capturePosition(attempt)?.sample
            val snapshot = CurrentMediaDeleteCoordinator.Snapshot(
                uri = target.playbackUri,
                positionMs = (playbackPosition?.positionMs ?: psc.position).coerceAtLeast(0L),
                durationMs = (playbackPosition?.durationMs ?: psc.duration).coerceAtLeast(0L),
                wasPlaying = !(player.paused ?: psc.pause),
            )
            val effect = deleteCoordinator.confirm(snapshot)
            if (effect !is CurrentMediaDeleteCoordinator.Effect.Prepare) return
            if (!setDeletePlaybackPaused(attempt, true)) {
                deleteCoordinator.onPreparationFailed(effect.sessionId)
                showToast(getString(R.string.player_delete_media_changed))
                return
            }
            deleteTarget = target
            deletingPlayback = PlaybackRequestLifecycle.Deletion(effect.sessionId, attempt)
            deletePlaylistPlan = playlistPlan
            deleteSessionId = effect.sessionId
            deleteBusy = true
            historyDeleteRequested = true
            deleteHistoryRemoved = true
            setDeleteBusy(true)
            lifecycleScope.launch {
                if (!preparePlayerForDelete() || currentFilepath != snapshot.uri ||
                    !ownsNativePlayback(attempt)
                ) {
                    abortDeletePreparation(effect.sessionId, snapshot)
                    return@launch
                }
                val preparedEffect = deleteCoordinator.onPreparationCompleted(effect.sessionId)
                    ?: return@launch
                checkpointController.onDeleteStarted(historyGeneration)
                if (preparedEffect is CurrentMediaDeleteCoordinator.Effect.Stop) scheduleDeleteTimeout()
                applyDeleteEffect(preparedEffect)
            }
        }
    }

    private fun captureCurrentDeletePlaylistPlan(currentUri: String): CurrentMediaPlaylistPlan {
        val playlistUris = try {
            player.loadPlaylist().map { it.filename }
        } catch (e: Exception) {
            Log.w(TAG, "failed to snapshot playlist before delete: ${e.message}")
            listOf(currentUri)
        }
        val currentIndex = try {
            MPVLib.getPropertyInt("playlist-playing-pos")
                ?: MPVLib.getPropertyInt("playlist-pos")
        } catch (_: Exception) {
            null
        }
        return CurrentMediaPlaylistPlanner.plan(playlistUris, currentIndex, currentUri, ::uriForStorageAndOrigin)
    }

    private suspend fun preparePlayerForDelete(): Boolean {
        val controller = timelineController
        controller?.quiesceMediaAccess()
        return try {
            val released = withContext(Dispatchers.IO) {
                controller?.awaitMediaAccessQuiesced(DELETE_PREPARE_TIMEOUT_MS) ?: true
            }
            if (!released) return false
            withContext(Dispatchers.IO) {
                val idleFuture = submitMpvCommand {
                    // idle=once 会在 stop 后关闭核心；删除失败恢复前必须让主实例保持存活。
                    MPVLib.setPropertyString("idle", "yes")
                } ?: return@withContext false
                try {
                    idleFuture.get(DELETE_STOP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                } catch (e: Exception) {
                    idleFuture.cancel(true)
                    throw e
                }
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "prepare current media delete failed: ${e.message}")
            false
        }
    }

    private fun abortDeletePreparation(
        sessionId: Long,
        snapshot: CurrentMediaDeleteCoordinator.Snapshot,
    ) {
        if (activityUiGate.isDestroyed()) return
        if (!deleteCoordinator.onPreparationFailed(sessionId)) return
        clearAbortedDelete(snapshot)
    }

    private fun abortRejectedDeleteStop(sessionId: Long) {
        if (activityUiGate.isDestroyed()) return
        val snapshot = deleteCoordinator.onStopRejected(sessionId) ?: return
        clearAbortedDelete(snapshot)
    }

    private fun setDeletePlaybackPaused(attempt: PlaybackRequestLifecycle.Attempt, paused: Boolean): Boolean =
        MPVLib.seekForEntry(attempt.entryId, attempt.entryEpoch,
            arrayOf("set", "pause", if (paused) "yes" else "no"), 0L) >= 0

    private fun clearAbortedDelete(snapshot: CurrentMediaDeleteCoordinator.Snapshot) {
        cancelDeleteTimeout()
        val attempt = deletingPlayback?.attempt
        deletingPlayback = null
        deleteSessionId = 0L
        deletePlaylistPlan = null
        historyDeleteRequested = false
        deleteBusy = false
        historyGenerationFor(attempt)?.let(checkpointController::onDeleteAborted)
        restorePlayerAfterDelete()
        val sameMedia = attempt != null && ownsNativePlayback(attempt)
        if (sameMedia && attempt != null) setDeletePlaybackPaused(attempt, !snapshot.wasPlaying)
        finishAfterInstanceShutdown()
        postActivityUi {
            timelineController?.setPlaybackUri(currentFilepath)
            setDeleteBusy(false)
            showToast(
                getString(
                    if (sameMedia) R.string.player_delete_failed
                    else R.string.player_delete_media_changed,
                ),
            )
        }
    }

    private fun restorePlayerAfterDelete() {
        try {
            MPVLib.setPropertyString("idle", "once")
        } catch (e: Exception) {
            Log.w(TAG, "restore player idle mode failed: ${e.message}")
        }
    }

    private fun setDeleteBusy(busy: Boolean) {
        if (!activityUiGate.allowsUi()) return
        val enabled = !busy
        binding.deleteBtn.isEnabled = enabled
        binding.backBtn.isEnabled = enabled
        binding.prevBtn.isEnabled = enabled
        binding.nextBtn.isEnabled = enabled
        binding.playBtn.isEnabled = enabled
        binding.playlistBtn.isEnabled = enabled
        binding.overflowBtn.isEnabled = enabled
        binding.speedChip.isEnabled = enabled
        binding.playbackSeekbar.isEnabled = enabled
        binding.timelineMiniStrip.isEnabled = enabled
        binding.timelineDetailStrip.isEnabled = enabled
        binding.timelineDetailClose.isEnabled = enabled
    }

    private fun scheduleDeleteTimeout() {
        deleteTimeoutRunnable?.let(deleteHandler::removeCallbacks)
        val sessionId = deleteSessionId
        val runnable = Runnable {
            val attempt = deletingPlayback?.takeIf { it.operationId == sessionId }?.attempt
            val currentId = nativePlayingEntryId()
            if (attempt != null && currentId != null &&
                (currentId != attempt.entryId || MPVLib.playbackEntryEpoch() != attempt.entryEpoch)
            ) {
                abortRejectedDeleteStop(sessionId)
                return@Runnable
            }
            deleteRecoveryMessageRes = R.string.player_delete_stop_timeout
            applyDeleteEffect(deleteCoordinator.onStopTimeout(sessionId))
        }
        deleteTimeoutRunnable = runnable
        deleteHandler.postDelayed(runnable, DELETE_STOP_TIMEOUT_MS)
    }

    private fun scheduleDeleteRecoveryTimeout(sessionId: Long) {
        deleteTimeoutRunnable?.let(deleteHandler::removeCallbacks)
        val runnable = Runnable { failDeleteRecovery(sessionId) }
        deleteTimeoutRunnable = runnable
        deleteHandler.postDelayed(runnable, DELETE_RECOVERY_TIMEOUT_MS)
    }

    private fun cancelDeleteTimeout() {
        deleteTimeoutRunnable?.let(deleteHandler::removeCallbacks)
        deleteTimeoutRunnable = null
    }

    private fun applyDeleteEffect(effect: CurrentMediaDeleteCoordinator.Effect?) {
        if (activityUiGate.isDestroyed()) return
        when (effect) {
            null -> Unit
            is CurrentMediaDeleteCoordinator.Effect.Prepare -> Unit
            is CurrentMediaDeleteCoordinator.Effect.Stop -> {
                executeMpvCommand {
                    val stopped = try {
                        synchronized(nativePlaybackCommandLock) {
                            val attempt = deletingPlayback?.takeIf { it.operationId == effect.sessionId }?.attempt
                                ?: return@synchronized false
                            ownsNativePlayback(attempt) && MPVLib.seekForEntry(
                                attempt.entryId, attempt.entryEpoch, arrayOf("stop"), 0L,
                            ) >= 0
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "delete stop command failed: ${e.message}")
                        false
                    }
                    if (!stopped) eventUiHandler.post { abortRejectedDeleteStop(effect.sessionId) }
                }
            }
            is CurrentMediaDeleteCoordinator.Effect.Delete -> {
                cancelDeleteTimeout()
                lifecycleScope.launch {
                    val result = withContext(NonCancellable + Dispatchers.IO) {
                        val mediaDeleted = try {
                            performCurrentDelete(effect.snapshot)
                        } catch (e: Exception) {
                            Log.w(TAG, "delete current media failed: ${e.message}")
                            false
                        }
                        val historyRemoved = if (mediaDeleted) {
                            try {
                                deleteHistoryForUri(effect.snapshot.uri)
                            } catch (e: Exception) {
                                Log.w(TAG, "delete recent history failed: ${e.message}")
                                false
                            }
                        } else {
                            true
                        }
                        mediaDeleted to historyRemoved
                    }
                    deleteHistoryRemoved = result.second
                    if (!result.first) deleteRecoveryMessageRes = R.string.player_delete_failed
                    applyDeleteEffect(deleteCoordinator.onDeleteFinished(effect.sessionId, result.first))
                }
            }
            is CurrentMediaDeleteCoordinator.Effect.Recover -> startDeleteRecovery(effect)
            is CurrentMediaDeleteCoordinator.Effect.Restore -> restoreDeleteSnapshot(effect)
            is CurrentMediaDeleteCoordinator.Effect.Success -> completeDeleteSuccess(effect)
        }
    }

    private suspend fun performCurrentDelete(snapshot: CurrentMediaDeleteCoordinator.Snapshot): Boolean =
        withContext(Dispatchers.IO) {
            val target = deleteTarget ?: return@withContext false
            if (target.playbackUri != snapshot.uri) return@withContext false
            when (target.origin.kind) {
                PlaybackOrigin.Kind.SMB -> {
                    val plan = target.smbDeletePlan ?: return@withContext false
                    val repo = SmbRepository(ManualSmbRootDao(applicationContext), KeystoreCrypto)
                    val recycleBinManager = RecycleBinManager(
                        repo,
                        ManualRecycleBinDao(applicationContext),
                        ManualRecycleBinTransactionStore(applicationContext)
                    )
                    recycleBinManager.execute(plan) == SmbErrorCode.OK
                }
                PlaybackOrigin.Kind.FILE -> {
                    val path = target.origin.mediaPath ?: return@withContext false
                    val file = File(path)
                    file.isFile && file.canWrite() && file.delete()
                }
                PlaybackOrigin.Kind.CONTENT -> {
                    contentResolver.delete(Uri.parse(snapshot.uri), null, null) > 0
                }
            }
        }

    private fun onDeleteEndFile() {
        if (!deleteBusy) return
        // stop 的 END_FILE 到达后再次读回 Native 保护路径，确认释放成功再进入删除。
        val activePathReleased = try {
            MPVLib.smbGetActivePlayPath().isNullOrEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "failed to confirm active playback path release: ${e.message}")
            false
        }
        applyDeleteEffect(deleteCoordinator.onEndFile(deleteSessionId, activePathReleased))
    }

    private fun startDeleteRecovery(effect: CurrentMediaDeleteCoordinator.Effect.Recover) {
        cancelDeleteTimeout()
        deleteRecoverySessionId = effect.sessionId
        deleteRecoverySnapshot = effect.snapshot
        historyDeleteRequested = true
        scheduleDeleteRecoveryTimeout(effect.sessionId)
        executeMpvCommand {
            try {
                val request = deletingPlayback?.takeIf { it.operationId == effect.sessionId }?.attempt?.request
                if (request == null || !loadRequestEntry(request, effect.snapshot.uri, "replace", failure = null)) {
                    eventUiHandler.post { failDeleteRecovery(effect.sessionId) }
                }
            } catch (e: Exception) {
                Log.w(TAG, "delete recovery load failed: ${e.message}")
                eventUiHandler.post {
                    if (!activityUiGate.isDestroyed()) failDeleteRecovery(effect.sessionId)
                }
            }
        }
    }

    private fun restoreDeleteSnapshot(effect: CurrentMediaDeleteCoordinator.Effect.Restore) {
        cancelDeleteTimeout()
        val snapshot = effect.snapshot
        val generation = historyGeneration
        executeMpvCommand {
            val restored = try {
                if (activityUiGate.isDestroyed() ||
                    deleteRecoverySessionId != effect.sessionId ||
                    historyGeneration != generation ||
                    !checkpointController.isCurrent(generation) ||
                    checkpointController.currentUri(generation) != snapshot.uri
                ) {
                    false
                } else {
                    MPVLib.command(arrayOf("seek", (snapshot.positionMs / 1000.0).toString(), "absolute+exact"))
                    player.paused = !snapshot.wasPlaying
                    true
                }
            } catch (e: Exception) {
                Log.w(TAG, "restore deleted media snapshot failed: ${e.message}")
                false
            }
            if (activityUiGate.isDestroyed()) return@executeMpvCommand
            eventUiHandler.post {
                if (activityUiGate.isDestroyed()) return@post
                if (deleteRecoverySessionId != effect.sessionId) return@post
                if (historyGeneration != generation ||
                    !checkpointController.isCurrent(generation) ||
                    checkpointController.currentUri(generation) != snapshot.uri
                ) {
                    failDeleteRecovery(effect.sessionId)
                    return@post
                }
                if (!restored) {
                    failDeleteRecovery(effect.sessionId)
                    return@post
                }
                if (!deleteCoordinator.onRecoveryRestored(effect.sessionId)) return@post
                historyQueryJob?.cancel()
                pendingHistory = null
                historyQueryFinished = true
                historyFileLoaded = true
                recoveryWriteFenceGeneration = generation
                recoveryWriteFencePositionMs = snapshot.positionMs
                historyResumeSuppressed = true
                deleteRecoverySnapshot = null
                deleteRecoverySessionId = 0L
                deletePlaylistPlan = null
                historyDeleteRequested = false
                deleteBusy = false
                restorePlayerAfterDelete()
                postActivityUi {
                    timelineController?.setPlaybackUri(snapshot.uri)
                    deleteTarget?.let {
                        binding.deleteBtn.visibility = if (it.origin.canDelete) View.VISIBLE else View.GONE
                    }
                    setDeleteBusy(false)
                    showToast(getString(deleteRecoveryMessageRes))
                }
                deleteRecoveryMessageRes = R.string.player_delete_failed
                finishAfterInstanceShutdown()
            }
        }
    }

    private fun failDeleteRecovery(sessionId: Long) {
        if (activityUiGate.isDestroyed()) return
        if (deleteRecoverySessionId != sessionId) return
        cancelDeleteTimeout()
        deleteCoordinator.onRecoveryFailed(sessionId)
        deleteRecoverySnapshot = null
        deleteRecoverySessionId = 0L
        deletePlaylistPlan = null
        historyDeleteRequested = false
        historyResumeSuppressed = false
        recoveryWriteFenceGeneration = 0L
        recoveryWriteFencePositionMs = 0L
        deleteBusy = false
        restorePlayerAfterDelete()
        setDeleteBusy(false)
        currentFilepath?.let { uri ->
            refreshDeleteCapability(uri)
            postActivityUi { timelineController?.setPlaybackUri(uri) }
        }
        if (isHistoryCurrent(historyGeneration)) applyHistoryResumeIfReady()
        showToast(getString(R.string.player_delete_recovery_failed))
        finishAfterInstanceShutdown()
    }

    private fun completeDeleteSuccess(effect: CurrentMediaDeleteCoordinator.Effect.Success) {
        if (activityUiGate.isDestroyed()) return
        val deletion = deletingPlayback?.takeIf { it.operationId == effect.sessionId } ?: return
        if (!activityUiGate.allowsUi() && !playbackRequests.isInstanceShutDown()) {
            pendingDeleteSuccess = effect
            return
        }
        val request = deletion.attempt.request
        playbackRequests.recordDeletion(request)
        if (playbackRequests.selected() !== request) return
        cancelDeleteTimeout()
        historyDeleteRequested = true
        val target = deleteTarget
        val plan = deletePlaylistPlan
        if (!deleteHistoryRemoved) {
            Log.e(TAG, "media deleted but recent history commit failed")
            showToast(getString(R.string.player_delete_history_failed))
        }
        if (!playbackRequests.isInstanceShutDown() && plan != null && plan.nextUri != null && plan.nextIndex != null) {
            continueAfterDeleteSuccess(effect, plan, request)
            return
        }
        deletePlaylistPlan = null
        deleteCoordinator.onSuccessHandled(effect.sessionId)
        if (request.source?.getBooleanExtra(EXTRA_RETURN_TO_BROWSER, false) == true) {
            finishWithResult(RESULT_OK) { result ->
                target?.origin?.rootId?.let { result.putExtra(EXTRA_RETURN_ROOT_ID, it) }
                target?.origin?.parentPath?.let { result.putExtra(EXTRA_RETURN_PARENT_PATH, it) }
            }
        } else if (target?.origin?.kind == PlaybackOrigin.Kind.SMB && target.origin.rootId != null) {
            if (!playbackRequests.claimClose(request)) return
            appendFailureInbox?.detach(finishing = true)
            startActivity(
                BrowserReturnPolicy.intent(
                    this@MPVActivity,
                    BrowserReturnTarget(target.origin.rootId, target.origin.parentPath ?: ""),
                ),
            )
            finish()
        } else {
            finishWithResult(RESULT_OK)
        }
    }

    private fun continueAfterDeleteSuccess(
        effect: CurrentMediaDeleteCoordinator.Effect.Success,
        plan: CurrentMediaPlaylistPlan,
        request: PlaybackRequestLifecycle.Request,
    ) {
        val nextIndex = plan.nextIndex ?: return
        val playlistUri = memoryPlaylistUri(plan.remainingUris)
        deletePlaylistPlan = null
        deleteSessionId = 0L
        deleteTarget = null
        restorePlayerAfterDelete()
        timelineController?.setPlaybackUri(null)
        invalidateMpvMediaGeneration()
        beginPendingPlaylistStart(plan.nextIndex)
        executeMpvCommand {
            try {
                MPVLib.command(arrayOf("playlist-clear"))
                MPVLib.setPropertyString("playlist-start", nextIndex.toString())
                deleteBusy = false
                val loaded = loadRequestEntry(request, playlistUri, "replace", failure = null)
                deleteCoordinator.onSuccessHandled(effect.sessionId)
                eventUiHandler.post {
                    if (!activityUiGate.isDestroyed() && playbackRequests.selected() === request) {
                        setDeleteBusy(false)
                        if (loaded) finishAfterInstanceShutdown() else finishWithResult(RESULT_OK)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "failed to continue playlist after delete: ${e.message}")
                deleteBusy = false
                deleteCoordinator.onSuccessHandled(effect.sessionId)
                eventUiHandler.post {
                    if (!activityUiGate.isDestroyed() && playbackRequests.selected() === request) {
                        setDeleteBusy(false)
                        finishWithResult(RESULT_OK)
                    }
                }
            }
        }
    }

    private fun recordHistoryPosition() {
        val attempt = playbackRequests.playing() ?: return
        val generation = historyGenerationFor(attempt) ?: return
        val due = checkpointController.isPeriodicWriteDue(generation, SystemClock.elapsedRealtime())
        if (!due && historyQueryFinished && !historyResumeNeedsPosition &&
            !attempt.position.awaitsPlaybackProgress()
        ) return
        synchronized(nativePlaybackCommandLock) {
            val snapshot = capturePosition(attempt, progressNotification = true)
            if (due) saveHistoryCheckpoint(attempt, snapshot, periodic = true)
            if (historyResumeNeedsPosition && snapshot != null) {
                historyResumeNeedsPosition = false
                eventUiHandler.post {
                    if (isHistoryCurrent(generation)) applyHistoryResumeIfReady()
                }
            }
        }
    }

    private fun recordHistoryPause() {
        flushHistoryCheckpoint()
    }

    private fun releaseRecoveryWriteFenceIfReady(generation: Long, snapshot: PlaybackPositionLedger.Snapshot): Boolean {
        if (recoveryWriteFenceGeneration != generation) return true
        val expected = recoveryWriteFencePositionMs
        if (!snapshot.userConfirmed && snapshot.sample.positionMs < expected - 1_000L) return false
        historyDeleteRequested = false
        recoveryWriteFenceGeneration = 0L
        recoveryWriteFencePositionMs = 0L
        return true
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
        if (Looper.myLooper() != Looper.getMainLooper()) {
            val generation = playbackCommandGeneration.get()
            eventUiHandler.post {
                if (generation == playbackCommandGeneration.get()) onAudioFocusChange(type, source)
            }
            return
        }
        if (ignoreAudioFocus || isFinishing || activityUiGate.isDestroyed()) return
        when (type) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (audioFocusInterruption == null) {
                    audioFocusInterruption = beginPlaybackInterruption(PlaybackIntentController.Interruption.AUDIO_FOCUS)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (!audioFocusDucked) {
                    MPVLib.command(arrayOf("multiply", "volume", AUDIO_FOCUS_DUCKING.toString()))
                    audioFocusDucked = true
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (audioFocusDucked) {
                    val inv = 1f / AUDIO_FOCUS_DUCKING
                    MPVLib.command(arrayOf("multiply", "volume", inv.toString()))
                    audioFocusDucked = false
                }
                val token = audioFocusInterruption
                audioFocusInterruption = null
                token?.let(::endPlaybackInterruption)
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
    private var detailPanelSelected = false
    private var controlsDisplayRequested = false
    private var controlTouchActive = false
    private var controlTouchDownTime = 0L
    private var controlTouchX = 0f
    private var controlTouchY = 0f
    private var selectedDpadId = View.NO_ID
    private var pressedDpadView: View? = null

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

        val token = beginPlaybackInterruption(PlaybackIntentController.Interruption.DIALOG)
        return { endPlaybackInterruption(token) }
    }

    private fun updateStats() {
        if (!statsFPS)
            return
        binding.statsTextView.text = getString(R.string.ui_fps, player.estimatedVfFps)
    }

    private fun controlsShouldBeVisible(): Boolean {
        if (lockedUI)
            return false
        return useAudioUI || btnSelected != -1 || userIsOperatingSeekbar ||
            userIsOperatingTimeline || controlTouchActive
    }

    private fun controlPresentationAllowed(): Boolean =
        !lockedUI && !isInPictureInPictureMode && !activityIsStopped && activityUiGate.allowsUi()

    private fun controlPanelVisible(): Boolean =
        if (detailPanelSelected) binding.timelineDetailRoot.visibility == View.VISIBLE
        else binding.bottomControls.visibility == View.VISIBLE

    private fun cancelControlFade() {
        fadeHandler.removeCallbacks(fadeRunnable)
        fadeRunnable.cancelCurrent()
    }

    private fun scheduleControlFade() {
        fadeHandler.removeCallbacks(fadeRunnable)
        if (controlPresentationAllowed() && controlsDisplayRequested &&
            controlPanelVisible() && !controlsShouldBeVisible()
        ) fadeHandler.postDelayed(fadeRunnable, CONTROLS_DISPLAY_TIMEOUT)
    }

    private fun applyControlPresentation(forceHidden: Boolean = false) {
        val filmstripWasVisible = binding.timelineMiniStrip.visibility == View.VISIBLE ||
            binding.timelineDetailRoot.visibility == View.VISIBLE
        val visible = !forceHidden && controlsDisplayRequested && controlPresentationAllowed()
        val normal = visible && !detailPanelSelected
        binding.topBar.visibility = if (normal) View.VISIBLE else View.GONE
        binding.bottomControls.visibility = if (normal) View.VISIBLE else View.GONE
        binding.timelineDetailRoot.visibility =
            if (visible && detailPanelSelected) View.VISIBLE else View.GONE
        binding.timelineMiniStrip.visibility =
            if (normal && binding.timelineMiniStrip.renderMode !=
                `is`.xyz.mpv.timeline.TimelineRenderMode.PRODUCT_OFF_GONE
            ) View.VISIBLE else View.GONE
        binding.topBar.alpha = 1f
        binding.bottomControls.alpha = 1f
        binding.timelineDetailRoot.alpha = 1f
        binding.statsTextView.visibility = if (normal && statsFPS) View.VISIBLE else View.GONE
        if (visible && detailPanelSelected) binding.timelineDetailRoot.bringToFront()
        val filmstripVisible = binding.timelineMiniStrip.visibility == View.VISIBLE ||
            binding.timelineDetailRoot.visibility == View.VISIBLE
        if (!filmstripWasVisible && filmstripVisible) timelineController?.onFilmstripShown()
    }

    private fun clearControlInput() {
        if (btnSelected >= 0) {
            dpadButtons().elementAtOrNull(btnSelected)?.let { selectedDpadId = it.id }
        }
        pressedDpadView = null
        val groups = arrayOf(binding.botRow5, binding.topBar)
        for (group in groups) {
            for (i in 0 until group.childCount) {
                group.getChildAt(i).apply {
                    isPressed = false
                    isSelected = false
                    clearFocus()
                }
            }
        }
        binding.timelineDetailClose.apply {
            isPressed = false
            isSelected = false
            clearFocus()
        }
    }

    private fun cancelActiveControlTouch() {
        if (!controlTouchActive) return
        controlTouchActive = false
        val cancel = MotionEvent.obtain(
            controlTouchDownTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL,
            controlTouchX, controlTouchY, 0
        )
        try {
            binding.root.dispatchTouchEvent(cancel)
        } finally {
            cancel.recycle()
        }
    }

    /** 后台、锁定或销毁只收起界面；在途触摸仍沿原 View/Controller 取消协议收束。 */
    internal fun suspendControlPresentation() {
        if (!this::binding.isInitialized) return
        cancelControlFade()
        fadeHandler.removeCallbacks(fadeRunnable2)
        binding.unlockBtn.animate().setListener(null).cancel()
        cancelActiveControlTouch()
        clearControlInput()
        mightWantToToggleControls = false
        applyControlPresentation(forceHidden = true)
        binding.unlockBtn.visibility = View.GONE
    }

    internal fun restoreControlPresentation() {
        if (controlsDisplayRequested && controlPresentationAllowed()) showControls()
        else suspendControlPresentation()
    }

    /** Host 与 Activity 共享实际详情呈现，不从显隐反向打开或关闭媒体会话。 */
    internal fun presentTimelineDetail(show: Boolean) {
        cancelControlFade()
        clearControlInput()
        detailPanelSelected = show
        mightWantToToggleControls = false
        if (show && controlPresentationAllowed()) controlsDisplayRequested = true
        applyControlPresentation()
        updateSelectedDpadButton()
        scheduleControlFade()
    }

    internal fun closeTimelineDetail() {
        timelineController?.closeDetail()
        // Controller 保留原迷你条承接动作；界面隐藏意图仍由 Activity 最终约束。
        applyControlPresentation()
    }

    /** Make controls visible, also controls the timeout until they fade. */
    private fun showControls() {
        if (!controlPresentationAllowed()) {
            suspendControlPresentation()
            return
        }
        cancelControlFade()
        controlsDisplayRequested = true
        applyControlPresentation()
        updateSelectedDpadButton()
        if (!detailPanelSelected && statsFPS) updateStats()
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.show(WindowInsetsCompat.Type.navigationBars())
        scheduleControlFade()
    }

    /** Hide controls instantly */
    fun hideControls() {
        if (!controlPresentationAllowed()) {
            suspendControlPresentation()
            return
        }
        if (controlsShouldBeVisible()) return
        cancelControlFade()
        clearControlInput()
        controlsDisplayRequested = false
        applyControlPresentation()

        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
    }

    /** Start fading out the controls */
    private fun hideControlsFade() {
        if (!controlPresentationAllowed()) {
            suspendControlPresentation()
            return
        }
        if (!controlsDisplayRequested || !controlPanelVisible() || controlsShouldBeVisible()) return
        fadeHandler.removeCallbacks(fadeRunnable)
        fadeHandler.post(fadeRunnable)
    }

    /**
     * Toggle visibility of controls (if allowed)
     * @return future visibility state
     */
    private fun toggleControls(): Boolean {
        if (!controlPresentationAllowed())
            return false
        if (controlsShouldBeVisible())
            return true
        return if (controlPanelVisible() && !fadeRunnable.hasStarted) {
            hideControlsFade()
            false
        } else {
            showControls()
            true
        }
    }

    private fun showUnlockControls() {
        if (!lockedUI || isInPictureInPictureMode || !activityUiGate.allowsUi()) {
            binding.unlockBtn.visibility = View.GONE
            return
        }
        fadeHandler.removeCallbacks(fadeRunnable2)
        binding.unlockBtn.animate().setListener(null).cancel()

        binding.unlockBtn.alpha = 1f
        binding.unlockBtn.visibility = View.VISIBLE

        fadeHandler.postDelayed(fadeRunnable2, CONTROLS_DISPLAY_TIMEOUT)
    }

    override fun dispatchKeyEvent(ev: KeyEvent): Boolean {
        if (deleteBusy) return true
        if (!activityUiGate.allowsGestures() || isInPictureInPictureMode) {
            return super.dispatchKeyEvent(ev)
        }
        if (lockedUI) {
            showUnlockControls()
            return super.dispatchKeyEvent(ev)
        }
        if (::binding.isInitialized && binding.playbackSeekbar.hasFocus() &&
            (ev.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || ev.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
        ) return super.dispatchKeyEvent(ev)

        // try built-in event handler first, forward all other events to libmpv
        val handled = interceptDpad(ev) ||
                (ev.action == KeyEvent.ACTION_DOWN && interceptKeyDown(ev)) ||
                forwardPlayerKey(ev)
        if (handled) {
            return true
        }
        return super.dispatchKeyEvent(ev)
    }

    private fun forwardPlayerKey(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0) return player.onKey(event)
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN,
            KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END,
            KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> Unit
            else -> return player.onKey(event)
        }

        return synchronized(nativePlaybackCommandLock) {
            val attempt = playbackRequests.playing()
            val live = attempt?.let(::readNativePosition)
            val handled = player.onKey(event)
            if (handled && attempt != null && ownsNativePlayback(attempt)) {
                // mpv owns the binding and its repeat behavior. Only a native seek can confirm it.
                val deadline = SystemClock.elapsedRealtime() + INPUT_SEEK_START_TIMEOUT_MS
                attempt.position.expectKeyboardSeek(live?.sample, live?.seeking == true, deadline)
                scheduleInputSeekExpiry(attempt)
            }
            handled
        }
    }

    private fun scheduleInputSeekExpiry(attempt: PlaybackRequestLifecycle.Attempt) {
        eventUiHandler.postDelayed({
            val expired = synchronized(nativePlaybackCommandLock) {
                if (!ownsNativePlayback(attempt)) return@postDelayed
                capturePosition(attempt)
                attempt.position.expireUnstartedInput(SystemClock.elapsedRealtime())
            }
            if (expired) applyInitialPositionIfReady(attempt)
        }, INPUT_SEEK_START_TIMEOUT_MS)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent?): Boolean {
        if (deleteBusy) return true
        if (!controlPresentationAllowed())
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
        return dispatchControlTouchEvent(ev) { super.dispatchTouchEvent(it) }
    }

    /** 分发到同一实际 View 树，并记录该树是否确实接收了触摸序列。 */
    internal fun dispatchControlTouchEvent(ev: MotionEvent, dispatch: (MotionEvent) -> Boolean): Boolean {
        if (deleteBusy) return true
        if (!controlPresentationAllowed()) {
            if (ev.action == MotionEvent.ACTION_UP || ev.action == MotionEvent.ACTION_DOWN)
                showUnlockControls()
            return dispatch(ev)
        }

        val touchX = ev.x
        val touchY = ev.y
        val handled = dispatch(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                controlTouchActive = handled
                controlTouchDownTime = ev.downTime
                if (handled) fadeHandler.removeCallbacks(fadeRunnable)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> controlTouchActive = false
        }
        if (controlTouchActive) {
            controlTouchX = touchX
            controlTouchY = touchY
        }
        if (handled) {
            if (controlPanelVisible())
                showControls()
            if (ev.action == MotionEvent.ACTION_UP)
                return true
        }
        if (ev.action == MotionEvent.ACTION_DOWN)
            mightWantToToggleControls = true
        if (ev.action == MotionEvent.ACTION_CANCEL) mightWantToToggleControls = false
        if (ev.action == MotionEvent.ACTION_UP && mightWantToToggleControls) {
            toggleControls()
        }
        return true
    }

    /**
     * Returns views eligible for dpad button navigation
     */
    private fun dpadButtons(): Sequence<View> {
        if (!controlPresentationAllowed() || !controlsDisplayRequested) return emptySequence()
        val groups: Array<ViewGroup> = if (detailPanelSelected) emptyArray()
        else arrayOf(binding.botRow5, binding.topBar)
        return sequence {
            if (detailPanelSelected && isControlViewInteractive(binding.timelineDetailClose)) {
                yield(binding.timelineDetailClose)
            }
            for (g in groups) {
                for (i in 0 until g.childCount) {
                    val view = g.getChildAt(i)
                    if (isControlViewInteractive(view))
                        yield(view)
                }
            }
        }
    }

    private fun isControlViewInteractive(view: View): Boolean {
        if (!controlPresentationAllowed() || !controlsDisplayRequested ||
            !view.isEnabled || !view.isFocusable
        ) return false
        var current = view
        while (true) {
            if (current.visibility != View.VISIBLE || current.alpha <= 0f) return false
            if (current === binding.root) return true
            current = current.parent as? View ?: return false
        }
    }

    private fun interceptDpad(ev: KeyEvent): Boolean {
        if (btnSelected == -1) { // UP and DOWN are always grabbed and overridden
            when (ev.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (ev.action == KeyEvent.ACTION_DOWN) { // activate dpad navigation
                        showControls()
                        val first = dpadButtons().firstOrNull() ?: return true
                        btnSelected = 0
                        selectedDpadId = first.id
                        updateSelectedDpadButton()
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
                    selectedDpadId = View.NO_ID
                    pressedDpadView?.isPressed = false
                    pressedDpadView = null
                    updateSelectedDpadButton()
                    hideControlsFade()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (ev.action == KeyEvent.ACTION_DOWN) {
                    val buttons = dpadButtons().toList()
                    if (buttons.isEmpty()) return true
                    pressedDpadView?.isPressed = false
                    pressedDpadView = null
                    btnSelected = (btnSelected + 1) % buttons.size
                    selectedDpadId = buttons[btnSelected].id
                    updateSelectedDpadButton()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (ev.action == KeyEvent.ACTION_DOWN) {
                    val buttons = dpadButtons().toList()
                    val count = buttons.size
                    if (count == 0) return true
                    pressedDpadView?.isPressed = false
                    pressedDpadView = null
                    btnSelected = (count + btnSelected - 1) % count
                    selectedDpadId = buttons[btnSelected].id
                    updateSelectedDpadButton()
                }
                return true
            }
            KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> {
                if (ev.action == KeyEvent.ACTION_DOWN && ev.repeatCount == 0) {
                    pressedDpadView?.isPressed = false
                    pressedDpadView = dpadButtons().elementAtOrNull(btnSelected)
                    pressedDpadView?.isPressed = true
                } else if (ev.action == KeyEvent.ACTION_UP) {
                    val view = pressedDpadView
                    pressedDpadView = null
                    view?.isPressed = false
                    if (ev.isCanceled || view == null ||
                        view !== dpadButtons().elementAtOrNull(btnSelected)
                    ) return true
                    // 500ms appears to be the standard
                    if (ev.eventTime - ev.downTime > 500L)
                        view.performLongClick()
                    else
                        view.performClick()
                }
                return true
            }
        }
        return false
    }

    private fun updateSelectedDpadButton() {
        val buttons = dpadButtons().toList()
        if (btnSelected >= 0 && buttons.isNotEmpty()) {
            btnSelected = buttons.indexOfFirst { it.id == selectedDpadId }.coerceAtLeast(0)
            selectedDpadId = buttons[btnSelected].id
        }
        buttons.forEachIndexed { i, child ->
            child.isSelected = i == btnSelected
            if (child.isSelected) child.requestFocus() else child.clearFocus()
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
            KeyEvent.KEYCODE_MEDIA_NEXT -> playlistNext()
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> playlistPrev()
            KeyEvent.KEYCODE_INFO -> toggleControls()
                KeyEvent.KEYCODE_MENU -> openPlayerOverflowMenu()
                KeyEvent.KEYCODE_GUIDE -> openPlayerOverflowMenu()
            KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> requestPlaybackPause()

            // (overrides a default binding)
            KeyEvent.KEYCODE_ENTER -> requestPlaybackPause()

            else -> unhandled++
        }

        return unhandled < 2
    }

    private fun onBackPressedImpl() {
        if (!activityUiGate.allowsUi() || isInPictureInPictureMode) return
        when (resolvePlayerBackAction(deleteBusy, lockedUI, detailPanelSelected)) {
            PlayerBackAction.BLOCK -> Unit
            PlayerBackAction.SHOW_UNLOCK -> showUnlockControls()
            PlayerBackAction.CLOSE_TIMELINE -> closeTimelineDetail()
            PlayerBackAction.EXIT -> finishPlayback(includeTimePos = true)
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
        presentPictureInPictureControls(state)
        if (state) return
        // 保留原系统退出规则；停止中的 Activity 不先恢复控件。
        if (activityIsStopped) {
            finishPlayback(includeTimePos = true)
        }
    }

    internal fun presentPictureInPictureControls(state: Boolean) {
        if (state) {
            lockedUI = true
            suspendControlPresentation()
            return
        }
        if (activityIsStopped) {
            suspendControlPresentation()
        } else if (lockedUI) unlockUI() else restoreControlPresentation()
    }

    private fun playlistPrev() = navigatePlaylist(-1)

    private fun playlistNext() = navigatePlaylist(1)

    private fun navigatePlaylist(delta: Int) = switchPlaylistItem {
        val target = playlistNavigationTarget(delta)
        if (target == null) arrayOf(if (delta < 0) "playlist-prev" else "playlist-next")
        else arrayOf("playlist-play-index", target.toString())
    }

    private fun switchPlaylistItem(command: () -> Array<String>?) {
        if (deleteBusy) return
        val generation = playbackCommandGeneration.get()
        val attempt = playbackRequests.playing()
        flushHistoryForSwitch {
            synchronized(nativePlaybackCommandLock) {
                if (deleteBusy || generation != playbackCommandGeneration.get()) return@flushHistoryForSwitch
                val args = command() ?: return@flushHistoryForSwitch
                // A rejected boundary navigation leaves the outgoing file and its input intact.
                if (MPVLib.commandWithStatus(args) >= 0 && playbackRequests.playing() === attempt) {
                    navigatingAwayFrom = attempt
                    invalidateMpvMediaGeneration()
                }
            }
        }
    }

    private fun playlistNavigationTarget(delta: Int): Int? {
        val playlistCount = try {
            MPVLib.getPropertyInt("playlist-count")
        } catch (_: Exception) {
            null
        }
        val playlistPos = try {
            MPVLib.getPropertyInt("playlist-pos")
        } catch (_: Exception) {
            null
        }
        val playlistPlayingPos = try {
            MPVLib.getPropertyInt("playlist-playing-pos")
        } catch (_: Exception) {
            null
        }
        return PlaylistNavigationController.targetIndex(
            playlistCount,
            playlistPos,
            playlistPlayingPos,
            delta,
        )
    }

    private fun showPendingPlaybackFailure() {
        if (!activityUiGate.allowsUi() || isFinishing) return
        val appendFailures = appendFailureInbox?.consume() ?: 0
        repeat(appendFailures) { showToast(getString(PlaybackFailureNotice.Phase.APPEND.messageRes)) }
        playbackRequests.selected()?.notice?.let { session ->
            PlaybackFailureNotice.consume(session) { showToast(getString(it.messageRes)) }
        }
    }

    private fun showToast(msg: String, cancel: Boolean = false) {
        if (!activityUiGate.allowsUi()) return
        if (cancel)
            toast?.cancel()
        toast = Toast.makeText(this, msg, Toast.LENGTH_SHORT).apply {
            setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, 0)
            show()
        }
    }

    // Intent/Uri parsing

    private fun parsePlaybackRequest(intent: Intent): ParsedPlaybackRequest? {
        val startPosition = intent.takeIf { it.action == Intent.ACTION_VIEW }
            ?.getIntExtra("position", -1)?.takeIf { it >= 0 }?.toLong()
        val streamUris = IntentCompat.getParcelableArrayListExtra(
            intent,
            Intent.EXTRA_STREAM,
            Uri::class.java,
        )
        if (!streamUris.isNullOrEmpty()) {
            val paths = streamUris.mapNotNull { uri ->
                if (uri.isHierarchical && !uri.isRelative) resolveUri(uri) else null
            }
            if (paths.isEmpty()) return null
            if (paths.size == 1) return ParsedPlaybackRequest(paths.single(), null, startPosition)

            val startUri = intent.getStringExtra(EXTRA_PLAYLIST_START_URI)
                ?.let(Uri::parse)
                ?.takeIf { it.isHierarchical && !it.isRelative }
                ?.let(::resolveUri)
            val startFromUri = startUri?.let(paths::indexOf)?.takeIf { it >= 0 }
            val startIndex = startFromUri
                ?: intent.getIntExtra(EXTRA_PLAYLIST_START_INDEX, 0)
                    .coerceIn(0, paths.lastIndex)
            val memoryUri = memoryPlaylistUri(paths)
            Log.v(TAG, "Created browser memory playlist URI (${paths.size}), start=$startIndex")
            return ParsedPlaybackRequest(memoryUri, startIndex, startPosition)
        }

        return parsePathFromIntent(intent)?.let { ParsedPlaybackRequest(it, null, startPosition) }
    }

    private fun memoryPlaylistUri(paths: List<String>): String =
        "memory://#EXTM3U\n${paths.joinToString("\n")}\n"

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
                    // exported Activity 的 custom extra 同样可能来自外部调用方。
                    val uri = Uri.parse(path)
                    if (uri.scheme.equals("nassmb", ignoreCase = true)) resolveUri(uri) else path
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
            "tcp", "udp", "lavf", "ftp" -> asString
            "nassmb" -> {
                if (SmbUriBuilder.parseStrict(asString) == null) {
                    Log.e(TAG, "rejecting nassmb URI without a valid V1 root path")
                    null
                } else {
                    asString
                }
            }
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
                        invalidateMpvMediaGeneration()
                        playbackRequests.selected()?.let { loadRequestEntry(it, path, "append") }
                        impl.refresh()
                    }
                }
            }
            override fun pickFile() = openFilePicker(FilePickerActivity.FILE_PICKER)

            override fun openUrl() {
                val helper = Utils.OpenUrlDialog(this@MPVActivity)
                with (helper) {
                    builder.setPositiveButton(R.string.dialog_ok) { _, _ ->
                        invalidateMpvMediaGeneration()
                        playbackRequests.selected()?.let { loadRequestEntry(it, helper.text, "append") }
                        impl.refresh()
                    }
                    builder.setNegativeButton(R.string.dialog_cancel) { dialog, _ -> dialog.cancel() }
                    create().show()
                }
            }

            override fun onItemPicked(item: MPVView.PlaylistItem) {
                item.entryId?.let { selected ->
                    switchPlaylistItem {
                        val count = MPVLib.getPropertyInt("playlist-count") ?: return@switchPlaylistItem null
                        val index = (0 until count).firstOrNull {
                            MPVLib.getPropertyString("playlist/$it/id")?.toLongOrNull() == selected
                        } ?: return@switchPlaylistItem null
                        arrayOf("playlist-play-index", index.toString())
                    }
                }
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
                invalidateMpvMediaGeneration()
                playbackRequests.selected()?.let { loadRequestEntry(it, uri, "replace") }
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
        if (lockedUI) {
            suspendControlPresentation()
            return
        }
        lockedUI = true
        suspendControlPresentation()
    }

    private fun unlockUI() {
        if (!lockedUI) return
        fadeHandler.removeCallbacks(fadeRunnable2)
        binding.unlockBtn.animate().setListener(null).cancel()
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
                synchronized(nativePlaybackCommandLock) {
                    val attempt = playbackRequests.playing()
                    if (attempt != null && ownsNativePlayback(attempt)) {
                        carriedPlaybackSpeed = if (speedOverrideEntry === attempt) {
                            CarriedPlaybackSpeed(attempt, speed)
                        } else {
                            null
                        }
                        player.playbackSpeed = speed
                    }
                }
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
            override fun ownsCurrentMedia() = ownsNativePlayback(playbackRequests.playing())
            override fun <T> withCurrentMedia(submit: () -> T): T? =
                synchronized(nativePlaybackCommandLock) {
                    if (!deleteBusy && ownsCurrentMedia()) submit() else null
                }
            override fun clampTimelineSubmission(timeSec: Double): Double =
                timeSec.coerceIn(0.0, currentSeekDurationSec() ?: Double.POSITIVE_INFINITY)
            override fun submitTimelineSeek(command: Array<String>, replyId: Long): Int {
                val attempt = playbackRequests.playing() ?: return -1
                val live = readNativePosition(attempt)
                attempt.position.beforeTransientSeek(live?.sample, live?.seeking == true)
                return MPVLib.seekForEntry(attempt.entryId, attempt.entryEpoch, command, replyId)
            }
            override fun onTransientSeekAbandoned() {
                synchronized(nativePlaybackCommandLock) {
                    playbackRequests.playing()?.position?.abandonTransientSeek()
                }
            }
            override fun onTransientSeekSettled(timeSec: Double, committed: Boolean) {
                synchronized(nativePlaybackCommandLock) {
                    val attempt = playbackRequests.playing() ?: return@synchronized
                    if (!ownsNativePlayback(attempt)) return@synchronized
                    val sample = PlaybackPositionLedger.Sample(
                        (timeSec * 1_000.0).roundToLong(), liveDurationMs() ?: psc.duration,
                    )
                    attempt.position.transientSeekSettled(sample, committed)
                    if (!committed) applyHistoryResumeIfReady()
                }
            }
            // live 读空时回退 psc.pause（属性回调缓存），避免 4× 暂停补图被误判为 playing。
            override fun isPaused() = player.paused ?: psc.pause
            override fun setPaused(paused: Boolean) {
                if (ownsCurrentMedia() && (paused || playbackIntent.allowsGestureResume(currentPlaybackMedia()))) {
                    player.paused = paused
                    if (!paused) playbackRequests.playing()?.position?.playbackResumed()
                }
            }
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
            override fun durationSec() = psc.duration / 1_000.0
            override fun timePosSec() =
                psc.positionFullSec ?: player.timePos ?: psc.positionSec.toDouble()
            override fun currentSeekPositionSec() = if (playerReady) player.timePos else null
            override fun setDetailHud(text: String) {
                binding.timelineDetailHud.text = text
            }
            override fun showDetail(show: Boolean) {
                presentTimelineDetail(show)
            }
            override fun isDetailVisible() =
                controlPresentationAllowed() && binding.timelineDetailRoot.visibility == View.VISIBLE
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
            it.onDurationOrViewport(psc.duration / 1_000.0, resources.displayMetrics.widthPixels.toFloat())
            // 勿在此处读 video-params：onCreate 时 libmpv 可能尚未 init。
        }
        binding.timelineDetailClose.setOnClickListener {
            if (!controlPresentationAllowed() || !binding.timelineDetailRoot.isVisible) return@setOnClickListener
            mightWantToToggleControls = false
            closeTimelineDetail()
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
                    backgroundPlayMode = "always"
                    restoreState()
                    submitUserPlaybackIntent(false) { moveTaskToBack(true) }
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
        if (useAudioUI || deleteTarget?.origin?.canDelete == true) showControls() else hideControls()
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
        timelineController?.onPlaybackTime(timelinePos)
    }

    private fun updatePlaybackDuration(duration: Int) {
        updateTopTime(psc.positionSec, duration)
        if (!userIsOperatingSeekbar && !userIsOperatingTimeline)
            binding.playbackSeekbar.max = duration * SEEK_BAR_PRECISION
        timelineController?.onDurationOrViewport(
            psc.duration / 1_000.0,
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
        override fun onPause() = requestPlaybackPause(true)
        override fun onPlay() = requestPlaybackPause(false)
        override fun onSeekTo(pos: Long) {
            executeUserSeek(pos / 1000.0, SeekInput.POSITION)
        }
        override fun onSkipToNext() {
            if (deleteBusy) return
            playlistNext()
        }
        override fun onSkipToPrevious() {
            if (deleteBusy) return
            playlistPrev()
        }
        override fun onSetRepeatMode(repeatMode: Int) {
            if (deleteBusy) return
            MPVLib.setPropertyString("loop-playlist",
                if (repeatMode == PlaybackStateCompat.REPEAT_MODE_ALL) "inf" else "no")
            MPVLib.setPropertyString("loop-file",
                if (repeatMode == PlaybackStateCompat.REPEAT_MODE_ONE) "inf" else "no")
        }
        override fun onSetShuffleMode(shuffleMode: Int) {
            if (deleteBusy) return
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
        when (property) {
            "current-tracks/audio/selected", "current-tracks/video/image" -> updateAudioUI()
            "hwdec-current" -> updateDecoderButton()
        }
        if (metaUpdated)
            updateMetadataDisplay()
    }

    private fun eventPropertyUi(property: String, value: Boolean) {
        when (property) {
            "pause" -> updatePlaybackStatus(value)
            "mute" -> { // indirectly from updateAudioPresence()
                updateAudioUI()
            }
        }
    }

    private fun eventPropertyUi(property: String, value: Long) {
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
        when (property) {
            "speed" -> updateSpeedButton()
        }
        if (metaUpdated)
            updateMetadataDisplay()
    }

    private fun eventUi(eventId: Int) {
        when (eventId) {
            MpvEvent.MPV_EVENT_SEEK -> timelineController?.onMpvSeekStarted()
            MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                timelineController?.onMpvPlaybackRestart()
                trackPrefApplier.onPlaybackRestart()
            }
        }
    }

    override fun eventProperty(property: String) {
        if (activityUiGate.isDestroyed() || trackPrefSession.isDestroyed()) return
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

        postActivityUi { eventPropertyUi(property, null, metaUpdated) }
    }

    override fun eventProperty(property: String, value: Boolean) {
        if (activityUiGate.isDestroyed() || trackPrefSession.isDestroyed()) return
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

        if (property == "pause" && value) {
            recordHistoryPause()
        }

        if (property != "pause") {
            postActivityUi { eventPropertyUi(property, value) }
            return
        }
        val pauseRevision = playbackIntent.revision
        val mediaGeneration = playbackCommandGeneration.get()
        val media = currentPlaybackMedia()
        val uiToken = activityUiGate.captureUiToken()
        eventUiHandler.post {
            if (activityUiGate.isDestroyed() || mediaGeneration != playbackCommandGeneration.get() ||
                media != currentPlaybackMedia() || psc.pause != value ||
                !playbackIntent.observePause(media, pauseRevision, value)
            ) return@post
            timelineController?.onHostPauseChanged(value)
            if (activityUiGate.isCurrent(uiToken)) eventPropertyUi(property, value)
        }
    }

    override fun eventProperty(property: String, value: Long) {
        if (activityUiGate.isDestroyed() || trackPrefSession.isDestroyed()) return
        val mediaGeneration = playbackCommandGeneration.get()
        if (psc.update(property, value))
            updateMediaSession()

        if (property == "time-pos") {
            recordHistoryPosition()
        }

        postActivityUi {
            if (property != "time-pos" || mediaGeneration == playbackCommandGeneration.get()) {
                eventPropertyUi(property, value)
            }
        }
    }

    override fun eventProperty(property: String, value: Double) {
        if (activityUiGate.isDestroyed() || trackPrefSession.isDestroyed()) return
        val mediaGeneration = playbackCommandGeneration.get()
        if (psc.update(property, value))
            updateMediaSession()

        if (property == "time-pos/full") {
            recordHistoryPosition()
        } else if (property == "duration/full") {
            synchronized(nativePlaybackCommandLock) { capturePosition(playbackRequests.playing()) }
            eventUiHandler.post {
                if (mediaGeneration == playbackCommandGeneration.get()) applyHistoryResumeIfReady()
            }
        }

        postActivityUi {
            if ((property != "time-pos/full" && property != "duration/full") ||
                mediaGeneration == playbackCommandGeneration.get()
            ) {
                eventPropertyUi(property, value)
            }
        }
    }

    override fun eventProperty(property: String, value: String) {
        if (activityUiGate.isDestroyed() || trackPrefSession.isDestroyed()) return
        val metaUpdated = psc.update(property, value)
        if (metaUpdated)
            updateMediaSession()

        postActivityUi { eventPropertyUi(property, value, metaUpdated) }
    }

    override fun eventEndFile(entryId: Long, reason: Int, insertedId: Long, insertedCount: Int) {
        if (activityUiGate.isDestroyed() || trackPrefSession.isDestroyed()) return
        val terminal = playbackRequests.end(entryId, reason, insertedId, insertedCount) ?: return
        val owner = terminal.attempt.request
        if (playbackRequests.selected() !== owner) return
        val deletingThisEntry = deleteBusy && deletingPlayback?.attempt === terminal.attempt
        val failure = terminal.failure.takeUnless { deletingThisEntry }
        val failureSession = owner.notice
        val endedMedia = currentPlaybackMedia()
        invalidateMpvMediaGeneration()
        val endedGeneration = playbackCommandGeneration.get()
        eventUiHandler.post {
            if (activityUiGate.isDestroyed() || playbackRequests.selected() !== owner) return@post
            if (endedMedia == currentPlaybackMedia()) playbackIntent.endMedia(endedMedia)
            if (endedGeneration == playbackCommandGeneration.get()) timelineController?.setPlaybackUri(null)
        }
        if (failure != null && failureSession != null) {
            PlaybackFailureNotice.post(failureSession, failure, ::showPendingPlaybackFailure) {
                playbackRequests.selected() === owner
            }
        }
        val endedUri = currentFilepath
        historyGenerationFor(terminal.attempt)?.let { generation ->
            val endReason = when {
                historyDeleteRequested -> PlaybackCheckpointController.EndReason.DELETE
                historyExitRequested -> PlaybackCheckpointController.EndReason.STOP
                reason == MpvEvent.MPV_END_FILE_REASON_EOF && terminal.attempt.position.mayComplete() ->
                    PlaybackCheckpointController.EndReason.EOF
                else -> PlaybackCheckpointController.EndReason.SWITCH
            }
            enqueueHistoryAction(
                checkpointController.onEnded(
                    generation,
                    endReason,
                    psc.position,
                    terminal.attempt.position.knownDurationMs() ?: psc.duration,
                    SystemClock.elapsedRealtime(),
                ),
            )
        }
        if (deletingThisEntry) onDeleteEndFile()
        MPVLib.smbSetActivePlayPath(activePlaybackOwnerId, null)
        if (deletingThisEntry) {
            applyDeleteEffect(deleteCoordinator.onActivePathReleased(deleteSessionId))
        }
        if (currentFilepath == endedUri) {
            currentFilepath = null
            if (!deleteBusy) deleteTarget = null
        }
        postActivityUi {
            if (currentFilepath == null && !deleteBusy) {
                binding.deleteBtn.visibility = View.GONE
            }
        }
        psc.eof()
        updateMediaSession()

        postActivityUi { eventUi(MpvEvent.MPV_EVENT_END_FILE) }
    }

    private fun beginPendingPlaylistStart(startIndex: Int?) {
        cancelPendingPlaylistStartRetry()
        pendingPlaylistStartController.begin(startIndex)
    }

    private fun cancelPendingPlaylistStartRetry() {
        pendingPlaylistStartRetry?.let(eventUiHandler::removeCallbacks)
        pendingPlaylistStartRetry = null
    }

    private fun schedulePendingPlaylistStartRetry(attempt: PlaybackRequestLifecycle.Attempt) {
        cancelPendingPlaylistStartRetry()
        val retry = Runnable {
            pendingPlaylistStartRetry = null
            captureMpvCommand { retryPendingPlaylistStart(attempt) }?.let(MpvCommandGate::execute)
        }
        pendingPlaylistStartRetry = retry
        eventUiHandler.postDelayed(retry, PLAYLIST_START_RETRY_DELAY_MS)
    }

    private fun retryPendingPlaylistStart(attempt: PlaybackRequestLifecycle.Attempt) {
        if (activityUiGate.isDestroyed() || !ownsNativePlayback(attempt)) return
        when (val action = pendingPlaylistStartAction()) {
            PlaylistStartAction.Wait -> schedulePendingPlaylistStartRetry(attempt)
            is PlaylistStartAction.Switch -> {
                cancelPendingPlaylistStartRetry()
                MPVLib.command(arrayOf("playlist-play-index", action.index.toString()))
                schedulePendingPlaylistStartRetry(attempt)
            }
            PlaylistStartAction.Accept,
            PlaylistStartAction.FallbackZero -> {
                cancelPendingPlaylistStartRetry()
                MPVLib.setPropertyString("playlist-start", "auto")
                startCurrentFileSession(attempt)
                postActivityUi { eventUi(MpvEvent.MPV_EVENT_START_FILE) }
            }
            PlaylistStartAction.None -> cancelPendingPlaylistStartRetry()
        }
    }

    private fun pendingPlaylistStartAction(): PlaylistStartAction {
        val playlistCount = try {
            MPVLib.getPropertyInt("playlist-count")
        } catch (_: Exception) {
            null
        }
        val playlistPos = try {
            MPVLib.getPropertyInt("playlist-pos")
        } catch (_: Exception) {
            null
        }
        val playlistPlayingPos = try {
            MPVLib.getPropertyInt("playlist-playing-pos")
        } catch (_: Exception) {
            null
        }
        return pendingPlaylistStartController.onStartFile(
            playlistCount,
            playlistPos,
            playlistPlayingPos,
        )
    }

    private fun startCurrentFileSession(attempt: PlaybackRequestLifecycle.Attempt) {
        if (!ownsNativePlayback(attempt) || !playbackRequests.admit(attempt)) return
        attempt.explicitStart?.takeUnless { it.requiresSeek }?.let {
            attempt.position.seekAccepted(it.positionMs, priorMs = null)
        }
        val generation = trackPrefSession.startNewSession()
        trackPrefScanJob?.cancel()
        pendingSubtitleAdd.clear()
        pendingAudioAdd.clear()
        currentFilepath = null
        MPVLib.smbSetActivePlayPath(activePlaybackOwnerId, null)
        val cmds = onloadCommands.toTypedArray()
        onloadCommands.clear()
        for (command in cmds) MPVLib.command(command)
        synchronized(nativePlaybackCommandLock) {
            if (ownsNativePlayback(attempt)) {
                // mpv restores the value saved by the first file-local write at unload.
                carriedPlaybackSpeed?.takeIf { it.entry !== attempt }?.let {
                    player.restorePlaybackSpeedForNewFile(it.speed)
                    carriedPlaybackSpeed = null
                }
                if (speedOverrideEntry !== attempt) speedOverrideEntry = null
            }
        }
        if (this.statsLuaMode > 0 && !didApplyStartupStats) {
            MPVLib.command(arrayOf("script-binding", "stats/display-page-${this.statsLuaMode}-toggle"))
        }

        didApplyStartupStats = true
        eventUiHandler.post {
            if (trackPrefSession.isCurrent(generation) && playbackRequests.playing() === attempt) {
                playbackIntent.startMedia(generation)
            }
        }

        bindCurrentFilePath(attempt, generation)
        if (attempt.fileLoaded) postHistoryFileLoaded(attempt)
    }

    private fun bindCurrentFilePath(attempt: PlaybackRequestLifecycle.Attempt, generation: Long) {
        if (historyGenerationFor(attempt) != null || !ownsNativePlayback(attempt)) return
        // The property is live and may already describe the next file if START_FILE was queued.
        val uri = try {
            MPVLib.getPropertyString("path")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read current mpv path: ${e.message}")
            null
        }?.takeIf { it.isNotBlank() } ?: return
        synchronized(playbackRequests) {
            if (!trackPrefSession.isCurrent(generation) || historyGenerationFor(attempt) != null ||
                !ownsNativePlayback(attempt)
            ) return
            beginHistorySession(uri)
        }
        MPVLib.smbSetActivePlayPath(activePlaybackOwnerId, uri)
        eventUiHandler.post {
            if (!trackPrefSession.isCurrent(generation) || playbackRequests.playing() !== attempt) return@post
            currentFilepath = uri
            if (!deleteBusy) refreshDeleteCapability(uri)
            startTrackPreferenceSession(uri, generation)
        }
        // Queue the new timeline session before position notifications from this entry.
        postActivityUi {
            if (trackPrefSession.isCurrent(generation) && playbackRequests.playing() === attempt && !deleteBusy) {
                timelineController?.setPlaybackUri(uri)
                updatePlaybackDuration(psc.durationSec)
                if (psc.position >= 0L) updatePlaybackPos(psc.positionSec, updateTimeline = true)
            }
        }
    }

    private fun beginNativePlaybackEntry() {
        // Property notifications can arrive while the playlist confirms the selected entry.
        navigatingAwayFrom = null
        invalidateMpvMediaGeneration()
        psc.eof()
        val generation = playbackCommandGeneration.get()
        postActivityUi {
            if (generation == playbackCommandGeneration.get() && videoGestureMediaGeneration != generation) {
                resetVideoGesture()
            }
        }
    }

    override fun eventStartFile(entryId: Long) {
        eventStartFile(entryId, 0L)
    }

    override fun eventStartFile(entryId: Long, entryEpoch: Long) {
        if (activityUiGate.isDestroyed() || trackPrefSession.isDestroyed()) return
        val attempt = synchronized(nativePlaybackCommandLock) {
            val started = playbackRequests.start(entryId, entryEpoch) ?: return
            beginNativePlaybackEntry()
            started
        }
        eventUiHandler.post {
            if (!activityUiGate.isDestroyed() && playbackRequests.selected() === attempt.request) {
                publishPlaybackRequest(attempt.request)
            }
        }
        acceptNativePlaybackEntry(attempt)
    }

    private fun acceptNativePlaybackEntry(attempt: PlaybackRequestLifecycle.Attempt) {
        if (!ownsNativePlayback(attempt)) return
        when (val startAction = pendingPlaylistStartAction()) {
            PlaylistStartAction.Wait -> {
                schedulePendingPlaylistStartRetry(attempt)
                return
            }
            is PlaylistStartAction.Switch -> {
                cancelPendingPlaylistStartRetry()
                MPVLib.command(arrayOf("playlist-play-index", startAction.index.toString()))
                schedulePendingPlaylistStartRetry(attempt)
                return
            }
            PlaylistStartAction.Accept,
            PlaylistStartAction.FallbackZero -> {
                cancelPendingPlaylistStartRetry()
                MPVLib.setPropertyString("playlist-start", "auto")
            }
            PlaylistStartAction.None -> cancelPendingPlaylistStartRetry()
        }

        startCurrentFileSession(attempt)
        postActivityUi { eventUi(MpvEvent.MPV_EVENT_START_FILE) }
    }

    override fun event(eventId: Int) {
        if (activityUiGate.isDestroyed() || trackPrefSession.isDestroyed()) return
        postActivityUi { eventUi(eventId) }
    }

    override fun eventCommandReply(replyId: Long, error: Int) {
        if (replyId > PlaybackPositionLedger.USER_SEEK_REPLY_BASE) {
            val attempt = synchronized(nativePlaybackCommandLock) {
                val owner = playbackRequests.playing() ?: return
                if (!ownsNativePlayback(owner) || !owner.position.commandReplied(
                        replyId, error, SystemClock.elapsedRealtime() + INPUT_SEEK_START_TIMEOUT_MS,
                    )
                ) return
                owner
            }
            if (error < 0) eventUiHandler.post { applyInitialPositionIfReady(attempt) }
            else scheduleInputSeekExpiry(attempt)
            return
        }
        // Playback restart uses the same event thread and main handler.
        postActivityUi { timelineController?.onMpvCommandReply(replyId, error) }
    }

    override fun eventShutdown(instanceOwnerId: Long) {
        if (instanceOwnerId != activePlaybackOwnerId || activityUiGate.isDestroyed() ||
            !playbackRequests.onInstanceShutdown()
        ) return

        eventUiHandler.post {
            if (activityUiGate.isDestroyed()) return@post
            pendingPlayback = null
            player.clearPendingPlayback()
            finishAfterInstanceShutdown()
        }
    }

    private fun finishAfterInstanceShutdown() {
        if (activityUiGate.isDestroyed() || !playbackRequests.isInstanceShutDown()) return
        // An in-flight delete must settle before the single shutdown can close this Activity.
        pendingDeleteSuccess?.let { effect ->
            pendingDeleteSuccess = null
            completeDeleteSuccess(effect)
            return
        }
        if (!deleteCoordinator.shouldHoldShutdown) finishPlayback()
    }

    override fun eventPlaybackEntry(entryId: Long, eventId: Int) {
        if (activityUiGate.isDestroyed() || trackPrefSession.isDestroyed()) return

        if (eventId == MpvEvent.MPV_EVENT_SEEK || eventId == MpvEvent.MPV_EVENT_PLAYBACK_RESTART) {
            val attempt = playbackRequests.playing()?.takeIf { it.entryId == entryId } ?: return
            if (!ownsNativePlayback(attempt)) return
            if (eventId == MpvEvent.MPV_EVENT_PLAYBACK_RESTART) {
                if (!attempt.admitted && pendingPlaylistStartRetry == null) acceptNativePlaybackEntry(attempt)
                if (!playbackRequests.playbackRestarted(entryId)) return
                bindCurrentFilePath(attempt, currentPlaybackMedia())
                if (attempt.fileLoaded) postHistoryFileLoaded(attempt)
                synchronized(nativePlaybackCommandLock) {
                    if (attempt.position.isAwaitingSeek()) capturePosition(attempt, restarted = true)
                }
                eventUiHandler.post {
                    applyInitialPositionIfReady(attempt)
                }
            } else {
                if (!attempt.admitted) return
                synchronized(nativePlaybackCommandLock) {
                    if (ownsNativePlayback(attempt)) attempt.position.seekStarted()
                }
            }
            postActivityUi {
                if (playbackRequests.playing() === attempt) eventUi(eventId)
            }
            return
        }

        if (eventId == MpvEvent.MPV_EVENT_FILE_LOADED) {
            val deliverLoaded = playbackRequests.fileLoaded(entryId)
            val attempt = playbackRequests.playing()?.takeIf { it.entryId == entryId } ?: return
            if (!ownsNativePlayback(attempt)) return
            if (!deliverLoaded) {
                if (pendingPlaylistStartRetry == null) acceptNativePlaybackEntry(attempt)
                return
            }
            bindCurrentFilePath(attempt, currentPlaybackMedia())
            postHistoryFileLoaded(attempt)
        }
    }

    private fun postHistoryFileLoaded(attempt: PlaybackRequestLifecycle.Attempt) {
        eventUiHandler.post {
            val generation = historyGenerationFor(attempt) ?: return@post
            if (activityUiGate.isDestroyed() || playbackRequests.playing() !== attempt ||
                !checkpointController.isCurrent(generation) || historyFileLoaded
            ) return@post
            historyFileLoaded = true
            val recoverySnapshot = deleteRecoverySnapshot
            if (recoverySnapshot != null) {
                // 迟到的恢复回调不能把 A 的位置恢复到随后加载的 B。
                if (checkpointController.currentUri(generation) != recoverySnapshot.uri) {
                    failDeleteRecovery(deleteRecoverySessionId)
                    return@post
                }
                val effect = deleteCoordinator.onRecoveryLoaded(deleteRecoverySessionId)
                if (effect is CurrentMediaDeleteCoordinator.Effect.Restore) restoreDeleteSnapshot(effect)
            } else if (isHistoryCurrent(generation)) {
                applyInitialPositionIfReady(attempt)
            }
        }
    }

    private fun applyInitialPositionIfReady(attempt: PlaybackRequestLifecycle.Attempt) {
        if (playbackRequests.playing() !== attempt || !historyFileLoaded || deleteBusy) return
        applyRedirectedStart(attempt)
        applyHistoryResumeIfReady()
    }

    private fun applyRedirectedStart(attempt: PlaybackRequestLifecycle.Attempt) {
        if (attempt.explicitStart?.requiresSeek != true) return
        synchronized(nativePlaybackCommandLock) {
            if (!ownsNativePlayback(attempt)) return
            val start = playbackRequests.redirectedStartFor(attempt) ?: return
            // A caller's position belongs to the admitted child. A later user seek takes precedence.
            if (attempt.position.hasUserPosition()) {
                playbackRequests.consumeRedirectedStart(attempt)
                return
            }
            if (!attempt.position.mayResume()) return
            val targetMs = start.positionMs.coerceAtMost(liveDurationMs() ?: Long.MAX_VALUE)
            val live = readNativePosition(attempt)
            attempt.position.snapshot(live?.sample, live?.seeking == true)
            val seek = arrayOf("seek", (targetMs / 1_000.0).toString(), "absolute+exact")
            if (MPVLib.seekForEntry(attempt.entryId, attempt.entryEpoch, seek, 0L) >= 0) {
                playbackRequests.consumeRedirectedStart(attempt)
                val deadline = SystemClock.elapsedRealtime() + INPUT_SEEK_START_TIMEOUT_MS
                attempt.position.seekAccepted(targetMs, live?.sample?.positionMs, seekDeadlineMs = deadline)
                scheduleInputSeekExpiry(attempt)
            }
        }
    }

    // Gesture handler

    private class VideoSeek(
        val mediaGeneration: Long,
        var startPosition: Double?,
        val smooth: Boolean,
    ) {
        var interruption: PlaybackIntentController.Token? = null
    }

    private var videoGestureMediaGeneration: Long? = null
    private var videoPressMediaGeneration: Long? = null
    private var videoSeek: VideoSeek? = null
    private var initialBright = 0f
    private var initialVolume = 0
    private var maxVolume = 0

    private fun readSeekPositionSec(): Double? =
        player.timePos?.takeIf { it.isFinite() && it >= 0.0 }
            ?: (psc.position / 1000.0).takeIf { it >= 0.0 }

    private fun dispatchVideoTouch(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val generation = playbackCommandGeneration.get()
        if (videoGestureMediaGeneration != generation) {
            resetVideoGesture()
            videoGestureMediaGeneration = generation
        }
        if (action == MotionEvent.ACTION_DOWN) {
            videoPressMediaGeneration = generation
            timelineGestureLock.tryAcquire(GestureLockOwner.VIDEO)
        } else if (videoPressMediaGeneration != generation) {
            return true
        }
        val handled = gestures.onTouchEvent(event)
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL ||
            (action == MotionEvent.ACTION_DOWN && !handled)
        ) {
            longPressHandler.removeCallbacks(longPressRunnable)
            videoPressMediaGeneration = null
            finishVideoSeek()
            timelineGestureLock.release(GestureLockOwner.VIDEO)
        }
        return handled
    }

    private fun resetVideoGesture() {
        longPressHandler.removeCallbacks(longPressRunnable)
        if (::gestures.isInitialized) gestures.reset()
        videoPressMediaGeneration = null
        finishVideoSeek()
        finishLongPressSpeed()
    }

    private fun finishVideoSeek() {
        val interruption = videoSeek?.takeIf { it.mediaGeneration == playbackCommandGeneration.get() }?.interruption
        videoSeek = null
        if (interruption != null) endPlaybackInterruption(interruption)
    }

    private fun fadeGestureText() {
        fadeHandler.removeCallbacks(fadeRunnable3)
        binding.gestureTextView.visibility = View.VISIBLE

        fadeHandler.postDelayed(fadeRunnable3, 500L)
    }

    private fun finishLongPressSpeed() {
        synchronized(nativePlaybackCommandLock) {
            if (longPressSpeedActive && longPressSpeedMediaGeneration == playbackCommandGeneration.get() &&
                ownsNativePlayback(speedOverrideEntry)
            ) {
                player.playbackSpeed = savedPlaybackSpeed
            }
        }
        timelineGestureLock.release(GestureLockOwner.VIDEO)
        longPressSpeedActive = false
        longPressSpeedMediaGeneration = null
        if (activityUiGate.allowsUi() && ::binding.isInitialized) {
            binding.gestureTextView.visibility = View.GONE
        }
    }

    override fun onPropertyChange(p: PropertyChange, diff: Float) {
        // Activity 退后台/销毁后，手势回调不得再触碰 player 或 binding。
        if (!activityUiGate.allowsGestures()) return
        val generation = videoPressMediaGeneration ?: playbackCommandGeneration.get()
        if (generation != playbackCommandGeneration.get()) return
        if (userIsOperatingTimeline || !timelineGestureLock.allowsVideoGestures()) {
            if (p == PropertyChange.Seek || p == PropertyChange.Finalize) return
        }
        val gestureTextView = binding.gestureTextView
        when (p) {
            /* Drag gestures */
            PropertyChange.Init -> {
                mightWantToToggleControls = false

                finishVideoSeek()
                videoSeek = VideoSeek(
                    generation,
                    readSeekPositionSec(),
                    smoothSeekGesture,
                )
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
                fadeHandler.removeCallbacks(fadeRunnable3)
                gestureTextView.visibility = View.VISIBLE
                gestureTextView.text = ""
            }
            PropertyChange.Seek -> {
                val seek = videoSeek ?: return
                if (seek.mediaGeneration != playbackCommandGeneration.get() || deleteBusy) return
                val startPosition = seek.startPosition ?: readSeekPositionSec() ?: return
                seek.startPosition = startPosition
                val duration = currentSeekDurationSec() ?: return
                if (seek.smooth && seek.interruption == null) {
                    seek.interruption = beginPlaybackInterruption(PlaybackIntentController.Interruption.VIDEO_SEEK)
                }

                val newPosExact = (startPosition + diff).coerceIn(0.0, duration)
                val newPos = newPosExact.roundToInt()
                val newDiff = (newPosExact - startPosition).roundToInt()
                // 视频区横滑与时间线共用 Gate，避免与 Scrub 并发
                executeUserSeek(newPosExact, if (seek.smooth) SeekInput.POSITION else SeekInput.KEYFRAME, seek.mediaGeneration)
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
                finishVideoSeek()
                gestureTextView.visibility = View.GONE
            }

            /* Tap gestures */
            PropertyChange.SeekFixed -> {
                val seekTime = diff * 10f
                val newPos = psc.positionSec + seekTime.toInt() // only for display
                executeUserSeek(seekTime.toDouble(), SeekInput.RELATIVE, generation)

                val diffText = Utils.prettyTime(seekTime.toInt(), true)
                gestureTextView.text = getString(R.string.ui_seek_distance, Utils.prettyTime(newPos), diffText)
                fadeGestureText()
            }
            PropertyChange.PlayPause -> requestPlaybackPause()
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
                    synchronized(nativePlaybackCommandLock) {
                        val attempt = playbackRequests.playing()
                        if (!ownsNativePlayback(attempt)) return
                        if (!longPressSpeedActive || longPressSpeedMediaGeneration != generation) {
                            savedPlaybackSpeed = player.playbackSpeed ?: 1.0
                            longPressSpeedActive = true
                            longPressSpeedMediaGeneration = generation
                        }
                        speedOverrideEntry = attempt
                        player.setFileLocalPlaybackSpeed(longPressSpeedTarget)
                    }
                    gestureTextView.text = getString(R.string.long_press_speed_label) + " " +
                        String.format("%.1f×", longPressSpeedTarget)
                    gestureTextView.visibility = View.VISIBLE
                } else {
                    finishLongPressSpeed()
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
    // 收藏任务绑定 Activity 生命周期，结果 UI 仍需执行时复核前台代次。
    private fun addCurrentFavorite() {
        val path = currentFilepath ?: run {
            showToast(getString(R.string.player_favorite_root_missing))
            return
        }
        val favoritePath = path
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val dao = `is`.xyz.mpv.data.dao.ManualQuickAccessDao(applicationContext)
                    `is`.xyz.mpv.player.FavoriteController.addFavorite(dao, path)
                }
                val msgRes = when (result) {
                    `is`.xyz.mpv.player.AddFavoriteResult.Added -> R.string.player_favorite_added
                    `is`.xyz.mpv.player.AddFavoriteResult.Updated -> R.string.player_favorite_exists
                    `is`.xyz.mpv.player.AddFavoriteResult.RejectedRootMissing -> R.string.player_favorite_root_missing
                }
                postActivityUi {
                    if (currentFilepath == favoritePath) showToast(getString(msgRes))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "addCurrentFavorite failed: ${e.message}")
            }
        }
    }

    companion object {
        private val nextUserSeekReplyId = AtomicLong(PlaybackPositionLedger.USER_SEEK_REPLY_BASE)
        private val historyWriteLock = Any()
        private val historyWritesByUri = mutableMapOf<String, Job>()
        private val historyWritePermits = WeakHashMap<PlaybackRequestLifecycle.Attempt, String>()
        private val nextActivePlaybackOwnerId = AtomicLong(0)
        private const val TAG = "mpv"
        // how long should controls be displayed on screen (ms)
        private const val CONTROLS_DISPLAY_TIMEOUT = 3000L
        private const val EXTERNAL_TRACK_SETTLE_MS = 1000L
        private const val PENDING_TRACK_ADD_TIMEOUT_MS = 5000L
        private const val PLAYLIST_START_RETRY_DELAY_MS = 50L
        private const val HISTORY_READ_RETRY_DELAY_MS = 1_000L
        private const val INPUT_SEEK_START_TIMEOUT_MS = 5_000L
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
        const val EXTRA_MEDIA_DELETED = "extra_media_deleted"
        const val EXTRA_RETURN_TO_BROWSER = "extra_return_to_browser"
        const val EXTRA_RETURN_ROOT_ID = "extra_return_root_id"
        const val EXTRA_RETURN_PARENT_PATH = "extra_return_parent_path"
        const val EXTRA_PLAYLIST_START_URI = "extra_playlist_start_uri"
        const val EXTRA_PLAYLIST_START_INDEX = "extra_playlist_start_index"
        const val EXTRA_FOREGROUND_PLAYBACK_REQUEST = "extra_foreground_playback_request"
        private const val DELETE_STOP_TIMEOUT_MS = 5000L
        private const val DELETE_PREPARE_TIMEOUT_MS =
            `is`.xyz.mpv.timeline.FilmstripThumbnailWorker.DEFAULT_CANCEL_WAIT_MS
        private const val DELETE_RECOVERY_TIMEOUT_MS = 8000L
        // stream type used with AudioManager
        private const val STREAM_TYPE = AudioManager.STREAM_MUSIC
        // precision used by seekbar (1/s)
        private val playerActivityOwner = PlayerActivityOwner()
        private var activeNotificationPlayer: MPVActivity? = null

        internal fun dispatchPlaybackNotification(action: String) {
            val owner = activeNotificationPlayer ?: return
            when (action) {
                "PLAY_PAUSE" -> owner.requestPlaybackPause()
                "ACTION_PREV" -> owner.playlistPrev()
                "ACTION_NEXT" -> owner.playlistNext()
            }
        }

        private const val STATE_APPEND_FAILURE_TICKET = "append_failure_ticket"
        private const val STATE_PLAYBACK_DELETED = "playback_request_deleted"
        private const val STATE_PLAYBACK_ITEM = "playback_item"
        private const val STATE_PLAYBACK_INDEX = "playback_index"
        private const val STATE_PLAYBACK_QUEUE = "playback_queue"
        private const val STATE_PLAYBACK_PAUSED = "playback_paused"
        private const val STATE_PLAYBACK_POSITION_MS = "playback_position_ms"
        private const val EXTRA_END_FILE_REASON = "mpv_end_file_reason"
        private const val SEEK_BAR_PRECISION = 2
    }
}
