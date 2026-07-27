package `is`.xyz.mpv.player

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** V1.6 TrackPreferenceApplier 偏好应用状态机测试。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrackPreferenceApplierTest {

    private lateinit var store: TrackPreferenceStore
    private lateinit var mpv: TrackPreferenceApplier.MpvController
    private lateinit var applier: TrackPreferenceApplier

    private fun track(
        id: Int,
        lang: String? = null,
        externalFilename: String? = null
    ) = TrackIdentity(id, lang, externalFilename)

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("test_applier", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        store = TrackPreferenceStore(prefs)
        mpv = mock()
        applier = TrackPreferenceApplier(store, mpv)
    }

    @Test
    fun `START_FILE重置标记`() {
        applier.onStartFile("nassmb://smb/r1/Movies/a.mkv")
        // 内部状态通过后续 track-list 应用行为间接验证
        verifyNoInteractions(mpv)
    }

    @Test
    fun `trackListReady首次按存在的ID应用偏好并设置标记`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(sid = 3, aid = 2))
        applier.onStartFile(uri)
        applier.onTrackListReady(listOf(track(3)), listOf(track(2)))
        verify(mpv).setSid(3)
        verify(mpv).setAid(2)
    }

    @Test
    fun `trackListReady二次不重应用偏好`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(sid = 3))
        applier.onStartFile(uri)
        applier.onTrackListReady(listOf(track(3)), emptyList())
        applier.onTrackListReady(listOf(track(3)), emptyList())  // 第二次应被忽略
        verify(mpv, times(1)).setSid(3)
    }

    @Test
    fun `新文件START_FILE后可重新应用`() {
        val uri1 = "nassmb://smb/r1/Movies/a.mkv"
        val uri2 = "nassmb://smb/r1/Movies/b.mkv"
        store.saveForFile(uri1, TrackPreference(sid = 3))
        store.saveForFile(uri2, TrackPreference(sid = 5))
        applier.onStartFile(uri1)
        applier.onTrackListReady(listOf(track(3)), emptyList())
        applier.onStartFile(uri2)
        applier.onTrackListReady(listOf(track(5)), emptyList())
        verify(mpv).setSid(3)
        verify(mpv).setSid(5)
    }

    @Test
    fun `PLAYBACK_RESTART不触发应用`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(sid = 3))
        applier.onStartFile(uri)
        applier.onTrackListReady(listOf(track(3)), emptyList())
        // 即使 RESTART 后再 onTrackListReady 也不重应用
        applier.onPlaybackRestart()
        applier.onTrackListReady(listOf(track(3)), emptyList())
        verify(mpv, times(1)).setSid(3)
    }

    @Test
    fun `sid为负一调用setSid负一`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(sid = -1))
        applier.onStartFile(uri)
        applier.onTrackListReady(emptyList(), emptyList())
        verify(mpv).setSid(-1)
    }

    @Test
    fun `未指定字段不调用对应setter`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(sid = 3))  // 仅 sid
        applier.onStartFile(uri)
        applier.onTrackListReady(listOf(track(3)), emptyList())
        verify(mpv).setSid(3)
        verify(mpv, never()).setAid(any())
    }

    @Test
    fun `无偏好时不调用任何setter`() {
        applier.onStartFile("nassmb://smb/r1/Movies/a.mkv")
        applier.onTrackListReady(emptyList(), emptyList())
        verifyNoInteractions(mpv)
    }

    // V1.6 修复：lastAppliedSid/lastAppliedAid 暴露测试，供 preset=off 重申逻辑判断

    @Test
    fun `应用sid偏好后lastAppliedSid被设置`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(sid = 5))
        applier.onStartFile(uri)
        applier.onTrackListReady(listOf(track(5)), emptyList())
        assertEquals(5, applier.lastAppliedSid)
    }

    @Test
    fun `应用aid偏好后lastAppliedAid被设置`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(aid = 7))
        applier.onStartFile(uri)
        applier.onTrackListReady(emptyList(), listOf(track(7)))
        assertEquals(7, applier.lastAppliedAid)
    }

    @Test
    fun `无sid偏好时lastAppliedSid保持null`() {
        // store 中仅保存 aid，不保存 sid
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(aid = 7))
        applier.onStartFile(uri)
        applier.onTrackListReady(emptyList(), listOf(track(7)))
        assertNull(applier.lastAppliedSid)
        assertEquals(7, applier.lastAppliedAid)
    }

    @Test
    fun `START_FILE重置lastAppliedSid和lastAppliedAid`() {
        // 第一次应用 sid=5, aid=7
        val uri1 = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri1, TrackPreference(sid = 5, aid = 7))
        applier.onStartFile(uri1)
        applier.onTrackListReady(listOf(track(5)), listOf(track(7)))
        assertEquals(5, applier.lastAppliedSid)
        assertEquals(7, applier.lastAppliedAid)
        // 切换到新文件，应重置
        val uri2 = "nassmb://smb/r1/Movies/b.mkv"
        applier.onStartFile(uri2)
        assertNull(applier.lastAppliedSid)
        assertNull(applier.lastAppliedAid)
    }

    @Test
    fun `sid负一也设置lastAppliedSid为负一`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(sid = -1))
        applier.onStartFile(uri)
        applier.onTrackListReady(emptyList(), emptyList())
        assertEquals(-1, applier.lastAppliedSid)
    }

    @Test
    fun `临时ID不存在时等待而不是选择错误轨道`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(sid = 9))
        applier.onStartFile(uri)

        applier.onTrackListReady(listOf(track(1), track(2)), emptyList())

        verify(mpv, never()).setSid(any())
        assertNull(applier.lastAppliedSid)
    }

    @Test
    fun `语言身份按预设顺序解析当前文件轨道ID`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(subLang = "chi,zh"))
        applier.onStartFile(uri)

        applier.onTrackListReady(
            listOf(track(4, "zh"), track(8, "chi")),
            emptyList()
        )

        verify(mpv).setSid(8)
    }

    @Test
    fun `外挂字幕身份未出现时等待出现后选择`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        val external = "nassmb://smb/r1/Movies/a.zh.srt"
        store.saveForFile(
            uri,
            TrackPreference(sid = 7, subLang = "zh", subExternalFilename = external)
        )
        applier.onStartFile(uri)

        applier.onTrackListReady(listOf(track(1, "zh")), emptyList())
        verify(mpv, never()).setSid(any())

        applier.onTrackListReady(
            listOf(track(1, "zh"), track(11, "zh", external)),
            emptyList()
        )
        verify(mpv).setSid(11)
    }

    @Test
    fun `外挂字幕扫描确认无目标后按语言降级`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(
            uri,
            TrackPreference(
                sid = 7,
                subLang = "zh",
                subExternalFilename = "nassmb://smb/r1/Movies/a.zh.srt"
            )
        )
        applier.onStartFile(uri)
        val tracks = listOf(track(3, "zh"))

        applier.onTrackListReady(tracks, emptyList())
        verify(mpv, never()).setSid(any())

        applier.onExternalSubtitleLookupFinished()
        applier.onTrackListReady(tracks, emptyList())
        verify(mpv).setSid(3)
    }

    @Test
    fun `外挂字幕缺失时不复用保存的临时ID`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(
            uri,
            TrackPreference(
                sid = 7,
                subLang = "original",
                subExternalFilename = "nassmb://smb/r1/Movies/a.zh.srt"
            )
        )
        applier.onStartFile(uri)
        applier.onExternalSubtitleLookupFinished()

        applier.onTrackListReady(listOf(track(7, null)), emptyList())

        verify(mpv, never()).setSid(any())
    }

    @Test
    fun `默认语言在外挂字幕异步出现后应用`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        applier.onStartFile(uri, defaultSubLang = "eng")

        applier.onTrackListReady(listOf(track(1, "chi")), emptyList())
        verify(mpv, never()).setSid(any())

        applier.onTrackListReady(
            listOf(track(1, "chi"), track(6, "eng", "$uri.eng.srt")),
            emptyList()
        )
        verify(mpv).setSid(6)
    }

    @Test
    fun `用户手动选择后异步轨道变化不再覆盖`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        applier.onStartFile(uri, defaultSubLang = "eng")
        applier.onTrackListReady(listOf(track(1, "chi")), emptyList())

        applier.onUserSubtitleSelected()
        applier.onTrackListReady(listOf(track(1, "chi"), track(6, "eng")), emptyList())

        verify(mpv, never()).setSid(any())
    }

    @Test
    fun `字幕等待时音轨可独立应用`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(subLang = "eng", audioLang = "chi"))
        applier.onStartFile(uri)

        applier.onTrackListReady(listOf(track(1, "chi")), listOf(track(4, "chi")))

        verify(mpv, never()).setSid(any())
        verify(mpv).setAid(4)
    }

    @Test
    fun `默认关闭字幕在首个轨道列表到达时应用`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        applier.onStartFile(uri, defaultSubLang = "off")

        applier.onTrackListReady(emptyList(), emptyList())

        verify(mpv).setSid(-1)
    }
}
