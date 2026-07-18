# -*- coding: utf-8 -*-
from pathlib import Path

path = Path(r"E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/java/is/xyz/mpv/MPVActivity.kt")
text = path.read_text(encoding="utf-8")

# onCreate PiP/lock/title group — 顶栏已无这些按钮
old = """        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE))
            binding.topPiPBtn.visibility = View.GONE
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN))
            binding.topLockBtn.visibility = View.GONE

        if (showMediaTitle)
            binding.controlsTitleGroup.visibility = View.VISIBLE

        updateOrientation(true)"""

new = """        // PiP/Lock 不挤占 V3.5 顶栏；能力仍可从旧 Advanced 路径访问（非本切片验收）
        updateOrientation(true)"""

if old not in text:
    raise SystemExit("onCreate pip/lock block not found")
text = text.replace(old, new)

# Insert panel helper methods before openTopMenu
marker = "    private fun openTopMenu() {"
helpers = r'''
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
                override fun onPlaylist() = openPlaylistMenu(pauseForDialog())
            })
        }
        playerMenu!!.show(binding.overflowBtn)
    }

    private fun trackRows(type: String): List<TrackRow> {
        val tracks = player.tracks[type] ?: return emptyList()
        return tracks.map { TrackRow(it.mpvId, it.name ?: "Track ${it.mpvId}") }
    }

    private fun openAudioTrackPanel() {
        AudioTrackPanel(
            this,
            onSelect = { id -> player.aid = id; showControls() },
            onAddExternal = {
                openFilePickerFor(RCODE_EXTERNAL_AUDIO, R.string.open_external_audio) { result, data ->
                    if (result == RESULT_OK && data != null) {
                        val path = data.getStringExtra("path") ?: return@openFilePickerFor
                        val path2 = if (path.startsWith("content://")) translateContentUri(Uri.parse(path)) else path
                        MPVLib.command(arrayOf("audio-add", path2, "cached"))
                    }
                }
            }
        ).show(binding.bottomControls, trackRows("audio"), player.aid)
    }

    private fun openSubtitlePanel() {
        SubtitlePanel(this, object : SubtitlePanel.Callbacks {
            override fun onSelectPrimary(sid: Int) { player.sid = sid; showControls() }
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
                        MPVLib.command(arrayOf("sub-add", path2, "cached"))
                    }
                }
            }
            override fun currentDelayMs(): Int = SubtitleOptions.secondsToMs(player.subDelay ?: 0.0)
            override fun currentScale(): Double = MPVLib.getPropertyDouble("sub-scale") ?: 1.0
            override fun currentSecondarySid(): Int = player.secondarySid
        }).show(binding.bottomControls, trackRows("sub"), player.sid, player.secondarySid != -1)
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

'''

if "private fun openSpeedPanel()" in text:
    print("helpers already present")
else:
    if marker not in text:
        raise SystemExit("openTopMenu marker missing")
    text = text.replace(marker, helpers + marker)

path.write_text(text, encoding="utf-8")
print("phase4 ok")
