package `is`.xyz.mpv.player

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** V1.6 TrackPreferenceStore 三级合并/JSON/粒度降级测试。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrackPreferenceStoreTest {

    private lateinit var prefs: SharedPreferences

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        prefs = ctx.getSharedPreferences("test_track_pref", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    @Test
    fun `空存储返回默认TrackPreference`() {
        val store = TrackPreferenceStore(prefs)
        val p = store.get("nassmb://smb/r1/Movies/a.mkv")
        assertNull(p.sid)
        assertNull(p.aid)
        assertNull(p.subLang)
        assertNull(p.audioLang)
        assertNull(p.subExternalFilename)
        assertNull(p.audioExternalFilename)
    }

    @Test
    fun `saveForFile后get返回同一文件级偏好`() {
        val store = TrackPreferenceStore(prefs)
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(
            sid = 2,
            aid = 1,
            subLang = "zh",
            audioLang = "eng",
            subExternalFilename = "nassmb://smb/r1/Movies/a.zh.srt"
        ))
        val p = store.get(uri)
        assertEquals(2, p.sid)
        assertEquals(1, p.aid)
        assertEquals("zh", p.subLang)
        assertEquals("eng", p.audioLang)
        assertEquals("nassmb://smb/r1/Movies/a.zh.srt", p.subExternalFilename)
    }

    @Test
    fun `影片级覆盖目录级覆盖全局级`() {
        val store = TrackPreferenceStore(prefs)
        val dir = "nassmb://smb/r1/Movies"
        val file = "$dir/a.mkv"
        store.saveForGlobal(TrackPreference(audioLang = "eng"))
        store.saveForDir(dir, TrackPreference(subLang = "zh"))
        store.saveForFile(file, TrackPreference(sid = 30))
        val p = store.get(file)
        assertEquals(30, p.sid)
        assertEquals("zh", p.subLang)
        assertEquals("eng", p.audioLang)
    }

    @Test
    fun `目录级偏好对新文件生效`() {
        val store = TrackPreferenceStore(prefs)
        val dir = "nassmb://smb/r1/Movies"
        store.saveForDir(dir, TrackPreference(audioLang = "eng"))
        val p = store.get("$dir/new.mkv")
        assertEquals("eng", p.audioLang)
        assertNull(p.aid)
    }

    @Test
    fun `JSON解析失败时删除key并返回默认偏好`() {
        val uri = "nassmb://smb/r1/Movies/bad.mkv"
        val key = "track_pref_file:" + TrackPreferenceStore.hash(uri)
        prefs.edit().putString(key, "{broken json").commit()
        val store = TrackPreferenceStore(prefs)
        val p = store.get(uri)
        assertNull(p.sid)
        assertNull(p.aid)
        // key 已被清理
        assertNull(prefs.getString(key, null))
    }

    @Test
    fun `粒度为dir时saveForFile降级写目录级`() {
        val store = TrackPreferenceStore(prefs, granularity = "dir")
        val file = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(file, TrackPreference(sid = 5))
        // 影片级 key 应为空
        val fileKey = "track_pref_file:" + TrackPreferenceStore.hash(file)
        assertNull(prefs.getString(fileKey, null))
        // 目录级 key 应有值
        val dir = "nassmb://smb/r1/Movies"
        val dirKey = "track_pref_dir:" + TrackPreferenceStore.hash(dir)
        assertNotNull(prefs.getString(dirKey, null))
    }

    @Test
    fun `粒度为global时saveForFile和saveForDir均降级写全局且只保留稳定身份`() {
        val store = TrackPreferenceStore(prefs, granularity = "global")
        val file = "nassmb://smb/r1/Movies/a.mkv"
        val dir = "nassmb://smb/r1/Movies"
        store.saveForFile(file, TrackPreference(sid = 5, subLang = "zh"))
        store.saveForDir(dir, TrackPreference(aid = 7, audioLang = "eng"))
        val fileKey = "track_pref_file:" + TrackPreferenceStore.hash(file)
        val dirKey = "track_pref_dir:" + TrackPreferenceStore.hash(dir)
        val globalKey = "track_pref_global"
        assertNull(prefs.getString(fileKey, null))
        assertNull(prefs.getString(dirKey, null))
        val global = TrackPreferenceStore.parseJson(prefs.getString(globalKey, null)!!)
        assertNull(global.sid)
        assertNull(global.aid)
        assertEquals("zh", global.subLang)
        assertEquals("eng", global.audioLang)
    }

    @Test
    fun `hash稳定且不同URI不同`() {
        val a1 = TrackPreferenceStore.hash("nassmb://smb/r1/Movies/a.mkv")
        val a2 = TrackPreferenceStore.hash("nassmb://smb/r1/Movies/a.mkv")
        val b = TrackPreferenceStore.hash("nassmb://smb/r1/Movies/b.mkv")
        assertEquals(a1, a2)
        assertNotEquals(a1, b)
        assertEquals(32, a1.length) // SHA-256 前 16 字节 = 32 hex 字符
    }

    @Test
    fun `sid负一表示关闭字幕`() {
        val store = TrackPreferenceStore(prefs)
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(sid = -1))
        val p = store.get(uri)
        assertEquals(-1, p.sid)
    }

    @Test
    fun `granularityExposed暴露当前粒度`() {
        val storeFile = TrackPreferenceStore(prefs, "file")
        val storeDir = TrackPreferenceStore(prefs, "dir")
        val storeGlobal = TrackPreferenceStore(prefs, "global")
        assertEquals("file", storeFile.granularityExposed())
        assertEquals("dir", storeDir.granularityExposed())
        assertEquals("global", storeGlobal.granularityExposed())
    }

    @Test
    fun `目录粒度读取不受旧影片级键遮蔽`() {
        val file = "nassmb://smb/r1/Movies/a.mkv"
        TrackPreferenceStore(prefs, "file")
            .saveForFile(file, TrackPreference(sid = 9, subLang = "jpn"))
        val dirStore = TrackPreferenceStore(prefs, "dir")
        dirStore.saveForDir(
            "nassmb://smb/r1/Movies",
            TrackPreference(subLang = "eng")
        )

        val p = dirStore.get(file)

        assertNull(p.sid)
        assertEquals("eng", p.subLang)
    }

    @Test
    fun `全局粒度读取不受旧影片和目录级键遮蔽`() {
        val file = "nassmb://smb/r1/Movies/a.mkv"
        TrackPreferenceStore(prefs, "file")
            .saveForFile(file, TrackPreference(sid = 9, subLang = "jpn"))
        TrackPreferenceStore(prefs, "dir")
            .saveForDir("nassmb://smb/r1/Movies", TrackPreference(subLang = "eng"))
        val globalStore = TrackPreferenceStore(prefs, "global")
        globalStore.saveForGlobal(TrackPreference(audioLang = "chi"))

        val p = globalStore.get(file)

        assertNull(p.sid)
        assertNull(p.subLang)
        assertEquals("chi", p.audioLang)
    }

    @Test
    fun `旧目录偏好的正数ID不会跨文件复用`() {
        val dir = "nassmb://smb/r1/Movies"
        val dirKey = "track_pref_dir:" + TrackPreferenceStore.hash(dir)
        prefs.edit().putString(
            dirKey,
            TrackPreferenceStore.toJson(TrackPreference(
                sid = 9,
                aid = 8,
                subLang = "jpn",
                subExternalFilename = "$dir/a.jpn.srt"
            ))
        ).commit()

        val p = TrackPreferenceStore(prefs, "file").get("$dir/b.mkv")

        assertNull(p.sid)
        assertNull(p.aid)
        assertEquals("jpn", p.subLang)
        assertNull(p.subExternalFilename)
    }

    @Test
    fun `JSON往返保留稳定轨道身份字段`() {
        val pref = TrackPreference(
            sid = 2,
            aid = 3,
            subLang = "zh",
            audioLang = "eng",
            subExternalFilename = "file:///Movies/a.zh.srt",
            audioExternalFilename = "file:///Movies/a.eng.flac",
            updatedAt = 123L
        )

        assertEquals(pref, TrackPreferenceStore.parseJson(TrackPreferenceStore.toJson(pref)))
    }

    @Test
    fun `目录粒度记录选择时只保留可跨文件复用的语言`() {
        val pref = TrackPreferenceSelection.forSubtitle(
            "dir",
            TrackIdentity(
                id = 7,
                lang = "zh",
                externalFilename = "nassmb://smb/r1/Movies/a.zh.srt"
            )
        )

        assertNull(pref.sid)
        assertEquals("zh", pref.subLang)
        assertNull(pref.subExternalFilename)
    }

    @Test
    fun `影片粒度记录选择时保留ID和外挂文件身份`() {
        val pref = TrackPreferenceSelection.forSubtitle(
            "file",
            TrackIdentity(
                id = 7,
                lang = "zh",
                externalFilename = "nassmb://smb/r1/Movies/a.zh.srt"
            )
        )

        assertEquals(7, pref.sid)
        assertEquals("zh", pref.subLang)
        assertEquals("nassmb://smb/r1/Movies/a.zh.srt", pref.subExternalFilename)
    }

    @Test
    fun `目录粒度关闭字幕仍可跨文件复用`() {
        val pref = TrackPreferenceSelection.forSubtitle("dir", TrackIdentity(id = -1))

        assertEquals(-1, pref.sid)
        assertNull(pref.subLang)
    }

    @Test
    fun `字幕选择替换时清除旧外挂文件身份且保留音轨偏好`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        val store = TrackPreferenceStore(prefs)
        store.saveForFile(
            uri,
            TrackPreference(
                sid = 7,
                aid = 4,
                subLang = "zh",
                subExternalFilename = "file:///Movies/a.zh.srt"
            )
        )

        store.saveSubtitleForFile(uri, TrackPreference(sid = 2, subLang = "eng"))

        val p = store.get(uri)
        assertEquals(2, p.sid)
        assertEquals("eng", p.subLang)
        assertNull(p.subExternalFilename)
        assertEquals(4, p.aid)
    }

    // V1.6 单字段保存测试：验证 recordSubPreference/recordAudioPreference 不污染对方字段

    @Test
    fun `单字段保存sid不污染aid`() {
        val store = TrackPreferenceStore(prefs)
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        // 先同时保存 sid 和 aid
        store.saveForFile(uri, TrackPreference(sid = 3, aid = 5))
        // 用户切换字幕，仅保存 sid（不传 aid），不应覆盖已有 aid
        store.saveForFile(uri, TrackPreference(sid = 7))
        val p = store.get(uri)
        assertEquals(7, p.sid)
        assertEquals(5, p.aid)  // aid 应保留
    }

    @Test
    fun `单字段保存aid不污染sid`() {
        val store = TrackPreferenceStore(prefs)
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        store.saveForFile(uri, TrackPreference(sid = 3, aid = 5))
        // 用户切换音轨，仅保存 aid
        store.saveForFile(uri, TrackPreference(aid = 9))
        val p = store.get(uri)
        assertEquals(3, p.sid)  // sid 应保留
        assertEquals(9, p.aid)
    }

}
