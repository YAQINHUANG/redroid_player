# -*- coding: utf-8 -*-
from pathlib import Path

path = Path(r"E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/java/is/xyz/mpv/MPVActivity.kt")
text = path.read_text(encoding="utf-8")

old_init = """    @SuppressLint(\"ClickableViewAccessibility\")
    private fun initListeners() {
        with (binding) {
            prevBtn.setOnClickListener { playlistPrev() }
            nextBtn.setOnClickListener { playlistNext() }
            cycleAudioBtn.setOnClickListener { cycleAudio() }
            cycleSubsBtn.setOnClickListener { cycleSub() }
            playBtn.setOnClickListener { player.cyclePause() }
            cycleDecoderBtn.setOnClickListener { player.cycleHwdec() }
            cycleSpeedBtn.setOnClickListener { cycleSpeed() }
            topLockBtn.setOnClickListener { lockUI() }
            topPiPBtn.setOnClickListener { goIntoPiP() }
            topMenuBtn.setOnClickListener { openTopMenu() }
            unlockBtn.setOnClickListener { unlockUI() }
            playbackDurationTxt.setOnClickListener {
                useTimeRemaining = !useTimeRemaining
                updatePlaybackPos(psc.positionSec)
                updatePlaybackDuration(psc.durationSec)
            }

            cycleAudioBtn.setOnLongClickListener { pickAudio(); true }
            cycleSpeedBtn.setOnLongClickListener { pickSpeed(); true }
            cycleSubsBtn.setOnLongClickListener { pickSub(); true }
            prevBtn.setOnLongClickListener { openPlaylistMenu(pauseForDialog()); true }
            nextBtn.setOnLongClickListener { openPlaylistMenu(pauseForDialog()); true }
            cycleDecoderBtn.setOnLongClickListener { pickDecoder(); true }

            playbackSeekbar.setOnSeekBarChangeListener(seekBarChangeListener)
        }"""

new_init = """    @SuppressLint(\"ClickableViewAccessibility\")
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
        }"""

if old_init not in text:
    raise SystemExit("initListeners block not found")
text = text.replace(old_init, new_init)

replacements = [
    ("binding.controls.animate().cancel()", "binding.bottomControls.animate().cancel()"),
    ("binding.topControls.animate().cancel()", "binding.topBar.animate().cancel()"),
    ("binding.controls.alpha = 1f", "binding.bottomControls.alpha = 1f"),
    ("binding.topControls.alpha = 1f", "binding.topBar.alpha = 1f"),
    ("binding.controls.visibility != View.VISIBLE", "binding.bottomControls.visibility != View.VISIBLE"),
    (
        "binding.controls.visibility = View.VISIBLE\n            binding.topControls.visibility = View.VISIBLE",
        "binding.bottomControls.visibility = View.VISIBLE\n            binding.topBar.visibility = View.VISIBLE",
    ),
    (
        "binding.controls.visibility = View.GONE\n        binding.topControls.visibility = View.GONE",
        "binding.bottomControls.visibility = View.GONE\n        binding.topBar.visibility = View.GONE",
    ),
    (
        "binding.controls.visibility == View.VISIBLE && !fadeRunnable.hasStarted",
        "binding.bottomControls.visibility == View.VISIBLE && !fadeRunnable.hasStarted",
    ),
    (
        "val groups = arrayOf(binding.controlsButtonGroup, binding.topControls)",
        "val groups = arrayOf(binding.botRow5, binding.topBar)",
    ),
    ("binding.controls.updateLayoutParams<MarginLayoutParams>", "binding.bottomControls.updateLayoutParams<MarginLayoutParams>"),
]

for a, b in replacements:
    if a not in text:
        print("WARN missing:", a[:60])
    else:
        text = text.replace(a, b)

path.write_text(text, encoding="utf-8")
print("phase2 ok")
