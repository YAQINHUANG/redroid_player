package `is`.xyz.mpv.data.dao

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.data.entity.RecentEntity
import java.lang.reflect.Modifier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.mockito.kotlin.verify
import org.robolectric.annotation.Config
import org.robolectric.RobolectricTestRunner
import org.json.JSONArray
import org.json.JSONObject

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ManualRecentDaoTest {
    private lateinit var dao: ManualRecentDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("recent_manual", Context.MODE_PRIVATE).edit().clear().commit()
        dao = ManualRecentDao(context)
    }

    @Test
    fun `同一 URI 再次记录时只保留最新续播位置`() = runBlocking {
        dao.insert(RecentEntity(uri = "nassmb://smb/r1/Movies/a.mkv", title = "a", position = 100, duration = 1_000, lastPlayed = 10))
        dao.insert(RecentEntity(uri = "nassmb://smb/r1/Movies/a.mkv", title = "a", position = 800, duration = 1_000, lastPlayed = 20))

        val recent = dao.getRecent()

        assertEquals(1, recent.size)
        assertEquals(800, recent.single().position)
        assertEquals(20, recent.single().lastPlayed)
    }

    @Test
    fun `最近播放按时间倒序并遵守上限`() = runBlocking {
        dao.insert(RecentEntity(uri = "nassmb://smb/r1/a.mkv", title = "a", lastPlayed = 10))
        dao.insert(RecentEntity(uri = "nassmb://smb/r1/b.mkv", title = "b", lastPlayed = 30))
        dao.insert(RecentEntity(uri = "nassmb://smb/r1/c.mkv", title = "c", lastPlayed = 20))

        val recent = dao.getRecent(limit = 2)

        assertEquals(listOf("b", "c"), recent.map { it.title })
    }

    @Test
    fun `持久化超过100条时裁剪最旧记录`() = runBlocking {
        repeat(101) { index ->
            dao.insert(
                RecentEntity(
                    uri = "nassmb://smb/r1/$index.mkv",
                    title = "$index",
                    lastPlayed = index.toLong(),
                ),
            )
        }

        val recent = dao.getRecent(limit = Int.MAX_VALUE)

        assertEquals(100, recent.size)
        assertTrue(recent.none { it.title == "0" })
        assertEquals("100", recent.maxBy { it.lastPlayed }.title)
    }

    @Test
    fun `同步提交失败时返回失败且不覆盖旧数据`(): Unit = runBlocking {
        val context = mock<Context>()
        val prefs = mock<SharedPreferences>()
        val editor = mock<SharedPreferences.Editor>()
        val oldJson = JSONArray().put(
            JSONObject().apply {
                put("id", 1)
                put("uri", "nassmb://smb/r1/old.mkv")
                put("title", "old.mkv")
                put("position", 100)
                put("duration", 1000)
                put("lastPlayed", 1)
            },
        ).toString()
        whenever(context.getSharedPreferences("recent_manual", Context.MODE_PRIVATE)) doReturn prefs
        whenever(prefs.getString("items_json", null)) doReturn oldJson
        whenever(prefs.edit()) doReturn editor
        whenever(editor.putString(any(), any())) doReturn editor
        whenever(editor.commit()) doReturn false

        val result = ManualRecentDao(context).insert(
            RecentEntity(
                uri = "nassmb://smb/r1/new.mkv",
                title = "new.mkv",
                lastPlayed = 2,
            ),
        )

        assertEquals(-1L, result)
        assertEquals(oldJson, prefs.getString("items_json", null))
        verify(editor).commit()
    }

    @Test
    fun `兼容缺少位置和时长字段的旧JSON`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val legacyJson = JSONArray().put(
            JSONObject().apply {
                put("id", 7)
                put("uri", "nassmb://smb/r1/legacy.mkv")
                put("title", "legacy.mkv")
                put("lastPlayed", 9)
            },
        ).toString()
        context.getSharedPreferences("recent_manual", Context.MODE_PRIVATE)
            .edit()
            .putString("items_json", legacyJson)
            .commit()

        val item = ManualRecentDao(context).getByUri("nassmb://smb/r1/legacy.mkv")

        assertEquals(0L, item?.position)
        assertEquals(0L, item?.duration)
    }

    @Test
    fun `所有DAO实例必须共享同一存储锁`() {
        val field = ManualRecentDao::class.java.getDeclaredField("storageLock")

        assertTrue(Modifier.isStatic(field.modifiers))
    }
}
