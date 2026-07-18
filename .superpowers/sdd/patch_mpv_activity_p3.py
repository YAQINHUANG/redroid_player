# -*- coding: utf-8 -*-
from pathlib import Path

path = Path(r"E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/java/is/xyz/mpv/MPVActivity.kt")
text = path.read_text(encoding="utf-8")

# seekBarChangeListener -> delayed seek
old_seek = """    private val seekBarChangeListener = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
            if (!fromUser)
                return
            player.timePos = progress.toDouble() / SEEK_BAR_PRECISION
            // Note: don't call updatePlaybackPos() here either
        }

        override fun onStartTrackingTouch(seekBar: SeekBar) {
            userIsOperatingSeekbar = true
        }

        override fun onStopTrackingTouch(seekBar: SeekBar) {
            userIsOperatingSeekbar = false
            showControls() // re-trigger display timeout
        }
    }"""

new_seek = """    private val seekBarChangeListener = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
            if (!fromUser)
                return
            val dur = psc.durationSec.toDouble()
            val ui = seekController.onProgress(progress, dur)
            binding.seekBubble.visibility = View.VISIBLE
            binding.seekBubble.text = ui.bubbleText
        }

        override fun onStartTrackingTouch(seekBar: SeekBar) {
            userIsOperatingSeekbar = true
            seekController.onStart()
            showControls()
        }

        override fun onStopTrackingTouch(seekBar: SeekBar) {
            val t = seekController.onStop()
            if (t != null) {
                MPVLib.command(arrayOf("seek", "$t", "absolute+exact"))
            }
            binding.seekBubble.visibility = View.GONE
            userIsOperatingSeekbar = false
            showControls()
        }
    }"""

if old_seek not in text:
    raise SystemExit("seek listener not found")
text = text.replace(old_seek, new_seek)

# simplify updateAudioUI
old_audio = """    private fun updateAudioUI() {
        val audioButtons = arrayOf(R.id.prevBtn, R.id.cycleAudioBtn, R.id.playBtn,
                R.id.cycleSpeedBtn, R.id.nextBtn)
        val videoButtons = arrayOf(R.id.cycleAudioBtn, R.id.cycleSubsBtn, R.id.playBtn,
                R.id.cycleDecoderBtn, R.id.cycleSpeedBtn)

        val shouldUseAudioUI = isPlayingAudioOnly()
        if (shouldUseAudioUI == useAudioUI)
            return
        useAudioUI = shouldUseAudioUI
        Log.v(TAG, \"Audio UI: $useAudioUI\")

        val seekbarGroup = binding.controlsSeekbarGroup
        val buttonGroup = binding.controlsButtonGroup

        if (useAudioUI) {
            // Move prev/next file from seekbar group to buttons group
            Utils.viewGroupMove(seekbarGroup, R.id.prevBtn, buttonGroup, 0)
            Utils.viewGroupMove(seekbarGroup, R.id.nextBtn, buttonGroup, -1)

            // Change button layout of buttons group
            Utils.viewGroupReorder(buttonGroup, audioButtons)

            // Show song title and more metadata
            binding.controlsTitleGroup.visibility = View.VISIBLE
            Utils.viewGroupReorder(binding.controlsTitleGroup, arrayOf(R.id.titleTextView, R.id.minorTitleTextView))
            updateMetadataDisplay()

            showControls()
        } else {
            Utils.viewGroupMove(buttonGroup, R.id.prevBtn, seekbarGroup, 0)
            Utils.viewGroupMove(buttonGroup, R.id.nextBtn, seekbarGroup, -1)

            Utils.viewGroupReorder(buttonGroup, videoButtons)

            // Show title only depending on settings
            if (showMediaTitle) {
                binding.controlsTitleGroup.visibility = View.VISIBLE
                Utils.viewGroupReorder(binding.controlsTitleGroup, arrayOf(R.id.fullTitleTextView))
                updateMetadataDisplay()
            } else {
                binding.controlsTitleGroup.visibility = View.GONE
            }

            hideControls() // do NOT use fade runnable
        }

        // Visibility might have changed, so update
        updatePlaylistButtons()
    }"""

new_audio = """    private fun updateAudioUI() {
        // V1-UI-2: 固定 5 列底栏，不再动态搬移按钮组
        val shouldUseAudioUI = isPlayingAudioOnly()
        if (shouldUseAudioUI == useAudioUI)
            return
        useAudioUI = shouldUseAudioUI
        Log.v(TAG, \"Audio UI: $useAudioUI\")
        updateMetadataDisplay()
        updatePlaylistButtons()
        if (useAudioUI) showControls() else hideControls()
    }"""

if old_audio not in text:
    raise SystemExit("updateAudioUI not found")
text = text.replace(old_audio, new_audio)

old_meta = """    private fun updateMetadataDisplay() {
        if (!useAudioUI) {
            if (showMediaTitle)
                binding.fullTitleTextView.text = psc.meta.formatTitle()
        } else {
            binding.titleTextView.text = psc.meta.formatTitle()
            binding.minorTitleTextView.text = psc.meta.formatArtistAlbum()
        }
    }"""

new_meta = """    private fun updateMetadataDisplay() {
        val title = psc.meta.formatTitle()
        binding.titleTxt.text = if (useAudioUI) {
            listOfNotNull(title, psc.meta.formatArtistAlbum()).joinToString(\" — \")
        } else {
            title
        }
    }"""

if old_meta not in text:
    raise SystemExit("updateMetadataDisplay not found")
text = text.replace(old_meta, new_meta)

old_pos = """    private fun updatePlaybackPos(position: Int) {
        binding.playbackPositionTxt.text = Utils.prettyTime(position)
        if (useTimeRemaining) {
            val diff = psc.durationSec - position
            binding.playbackDurationTxt.text = if (diff <= 0)
                \"-00:00\"
            else
                Utils.prettyTime(-diff, true)
        }
        if (!userIsOperatingSeekbar)
            binding.playbackSeekbar.progress = position * SEEK_BAR_PRECISION

        // Note: do NOT add other update functions here just because this is called every second.
        // Use property observation instead.
        updateStats()
    }

    private fun updatePlaybackDuration(duration: Int) {
        if (!useTimeRemaining)
            binding.playbackDurationTxt.text = Utils.prettyTime(duration)
        if (!userIsOperatingSeekbar)
            binding.playbackSeekbar.max = duration * SEEK_BAR_PRECISION
    }"""

new_pos = """    private fun updatePlaybackPos(position: Int) {
        updateTopTime(position, psc.durationSec)
        if (!userIsOperatingSeekbar)
            binding.playbackSeekbar.progress = position * SEEK_BAR_PRECISION

        // Note: do NOT add other update functions here just because this is called every second.
        // Use property observation instead.
        updateStats()
    }

    private fun updatePlaybackDuration(duration: Int) {
        updateTopTime(psc.positionSec, duration)
        if (!userIsOperatingSeekbar)
            binding.playbackSeekbar.max = duration * SEEK_BAR_PRECISION
    }

    private fun updateTopTime(posSec: Int, durSec: Int) {
        binding.topTimeTxt.text = getString(
            R.string.ui_time_pair,
            SeekController.formatTime(posSec.toDouble()),
            SeekController.formatTime(durSec.toDouble())
        )
    }"""

if old_pos not in text:
    raise SystemExit("updatePlaybackPos not found")
text = text.replace(old_pos, new_pos)

old_dec = """    private fun updateDecoderButton() {
        binding.cycleDecoderBtn.text = when (player.hwdecActive) {
            \"mediacodec\" -> \"HW+\"
            \"no\" -> \"SW\"
            else -> \"HW\"
        }
    }

    private fun updateSpeedButton() {
        binding.cycleSpeedBtn.text = getString(R.string.ui_speed, psc.speed)
    }"""

new_dec = """    private fun updateDecoderButton() {
        // 解码按钮已移出底栏；Decode mode 在菜单中占位（V1-UI-3）
    }

    private fun updateSpeedButton() {
        binding.speedChip.text = SpeedPresets.formatLabel(psc.speed)
    }"""

if old_dec not in text:
    raise SystemExit("updateDecoder/Speed not found")
text = text.replace(old_dec, new_dec)

path.write_text(text, encoding="utf-8")
print("phase3 ok")
