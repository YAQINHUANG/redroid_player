package `is`.xyz.mpv.diagnostics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MediaInfoSectionBuilderTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun buildHdrSection_bt709_bt1886_returnsSDR() {
        val data = mapOf(
            "video-params/primaries" to "bt.709",
            "video-params/trc" to "bt.1886"
        )
        val builder = MediaInfoSectionBuilder(context) { data[it] }
        val section = builder.buildHdrSection()
        assertTrue("HDR 段应包含 SDR 标签，实际：$section", section.contains("SDR"))
    }

    @Test
    fun buildHdrSection_bt2020_smpte2084_returnsHDR10() {
        val data = mapOf(
            "video-params/primaries" to "bt.2020",
            "video-params/trc" to "smpte-2084"
        )
        val builder = MediaInfoSectionBuilder(context) { data[it] }
        val section = builder.buildHdrSection()
        assertTrue("HDR 段应包含 HDR10 标签，实际：$section", section.contains("HDR10"))
    }

    @Test
    fun buildHdrSection_bt2020_aribStdB67_returnsHLG() {
        val data = mapOf(
            "video-params/primaries" to "bt.2020",
            "video-params/trc" to "arib-std-b67"
        )
        val builder = MediaInfoSectionBuilder(context) { data[it] }
        val section = builder.buildHdrSection()
        assertTrue("HDR 段应包含 HLG 标签，实际：$section", section.contains("HLG"))
    }

    @Test
    fun buildHdrSection_unknownCombo_returnsRawValues() {
        val data = mapOf(
            "video-params/primaries" to "foo",
            "video-params/trc" to "bar"
        )
        val builder = MediaInfoSectionBuilder(context) { data[it] }
        val section = builder.buildHdrSection()
        assertTrue("HDR 段应包含 primaries 原值 foo，实际：$section", section.contains("foo"))
        assertTrue("HDR 段应包含 trc 原值 bar，实际：$section", section.contains("bar"))
    }

    @Test
    fun buildPlaybackSection_includesDecoderCacheDrops() {
        val data = mapOf(
            "video-format" to "hevc",
            "hwdec-current" to "mediacodec",
            "cache-buffering-state" to "80",
            "cache-speed" to "1250000",
            "demuxer-cache-duration" to "12.5",
            "vo-drop-frame-count" to "3",
            "drop-frame-count" to "5"
        )
        val builder = MediaInfoSectionBuilder(context) { data[it] }
        val section = builder.buildPlaybackSection()
        assertTrue("播放段应含解码器 mediacodec，实际：$section", section.contains("mediacodec"))
        assertTrue("播放段应含缓存字段，实际：$section", section.contains("80%"))
        assertTrue("播放段应含丢帧字段，实际：$section", section.contains("5"))
    }

    @Test
    fun buildBasicSection_includesResolutionCodecAudioTracksPath() {
        val data = mapOf(
            "video-params/w" to "1920",
            "video-params/h" to "1080",
            "video-params/pixelformat" to "yuv420p",
            "video-codec" to "hevc",
            "audio-codec" to "aac",
            "track-list/count" to "2",
            "track-list/0/type" to "audio",
            "track-list/0/lang" to "eng",
            "track-list/1/type" to "sub",
            "track-list/1/lang" to "chi",
            "path" to "smb://user:pass@host:445/share/movie.mkv"
        )
        val builder = MediaInfoSectionBuilder(context) { data[it] }
        val section = builder.buildBasicSection()
        assertTrue("基础段应含分辨率 1920×1080，实际：$section", section.contains("1920×1080"))
        assertTrue("基础段应含视频编解码 hevc，实际：$section", section.contains("hevc"))
        assertTrue("基础段应含音频 aac，实际：$section", section.contains("aac"))
        assertTrue("基础段应含音轨 eng，实际：$section", section.contains("eng"))
        assertTrue("基础段应含路径 host，实际：$section", section.contains("host"))
        assertTrue("基础段不应含明文密码 pass，实际：$section", !section.contains("pass"))
    }
}
