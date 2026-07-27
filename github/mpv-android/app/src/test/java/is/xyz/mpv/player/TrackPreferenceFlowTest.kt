package `is`.xyz.mpv.player

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** V1.6 运行时组件链路：会话 → pending → 存储 → 下一会话恢复。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrackPreferenceFlowTest {

    private lateinit var store: TrackPreferenceStore
    private val selectedSids = mutableListOf<Int>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_track_pref_flow", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        store = TrackPreferenceStore(prefs)
        selectedSids.clear()
    }

    @Test
    fun `人工外挂在当前会话出现后保存并在下一会话恢复`() {
        val uri = "nassmb://smb/r1/Movies/a.mkv"
        val external = "nassmb://smb/r1/Movies/a.zh.srt"
        val session = TrackPreferenceSessionGate()
        val pending = PendingTrackPreferenceAdd()
        val firstApplier = applier()
        val firstGeneration = session.startNewSession()

        firstApplier.onStartFile(uri)
        firstApplier.onUserSubtitleSelected()
        pending.begin(firstGeneration, external)
        val added = pending.consume(
            firstGeneration,
            listOf(TrackIdentity(11, "zh", external))
        )!!
        store.saveSubtitleForFile(
            uri,
            TrackPreferenceSelection.forSubtitle("file", added)
        )

        val secondGeneration = session.startNewSession()
        assertFalse(session.isCurrent(firstGeneration))
        val secondApplier = applier()
        secondApplier.onStartFile(uri)
        secondApplier.onTrackListReady(
            listOf(TrackIdentity(3, "zh"), TrackIdentity(14, "zh", external)),
            emptyList()
        )

        assertEquals(14, selectedSids.single())
        session.destroy()
        assertFalse(session.isCurrent(secondGeneration))
    }

    private fun applier() = TrackPreferenceApplier(
        store,
        object : TrackPreferenceApplier.MpvController {
            override fun setSid(sid: Int) {
                selectedSids += sid
            }

            override fun setAid(aid: Int) = Unit
        }
    )
}
