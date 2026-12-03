package `is`.xyz.mpv.timeline

import android.view.View
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.R
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [CandidateNativeShadow::class, HomeLaunchActivityShadow::class],
)
class CandidatePlaylistIdentityTest {
    @org.junit.After fun restoreNative() = CandidateNativeShadow.restore()

    @Before fun setup() = CandidateNativeShadow.reset()

    private fun row(change: String, after: Boolean, duplicate: Boolean = false) = auditScreen {
        val a = auditPath
        val b = "/storage/emulated/0/Movies/selected.mkv"
        val c = "/storage/emulated/0/Movies/other.mkv"
        seed(45000)
        val real = dao()
        val entered = CountDownLatch(1)
        val release = CompletableDeferred<Unit>()
        val held =
            object : RecentDao by real {
                override suspend fun insert(item: RecentEntity): Long {
                    entered.countDown()
                    release.await()
                    return real.insert(item)
                }
            }
        useDao(held)
        try {
            begin()
            join("historyQueryJob")
            positionIs(45.0)
            HomeLaunchMpvShadow.queue.clear()
            HomeLaunchMpvShadow.queue.addAll(
                listOf(a, b, c) + if (duplicate) listOf(b) else emptyList()
            )
            HomeLaunchMpvShadow.playlistEntryIds.putAll(mapOf(0 to 2L, 1 to 3L, 2 to 4L, 3 to 5L))
            media.onSeekTo(75000)
            drain()
            sendUserReply()
            fireSeekRestart()
            val restore: () -> Unit = {}
            h.call("openPlaylistMenu", restore)
            val list =
                checkNotNull(ShadowDialog.getLatestDialog().findViewById<RecyclerView>(R.id.list))
            val width = View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY)
            val height = View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY)
            list.measure(width, height)
            list.layout(0, 0, 800, 600)
            val holder = checkNotNull(list.findViewHolderForAdapterPosition(1))
            fun changeQueue() {
                val was = HomeLaunchMpvShadow.playlistEntryIds[HomeLaunchMpvShadow.playingIndex]
                val newIds =
                    when (change) {
                        "remove" -> if (duplicate) listOf(2L, 4L, 5L) else listOf(2L, 4L)
                        "move" -> listOf(2L, 4L, 3L)
                        else -> listOf(2L, 3L, 4L)
                    }
                val paths = mapOf(2L to a, 3L to b, 4L to c, 5L to b)
                HomeLaunchMpvShadow.queue.clear()
                HomeLaunchMpvShadow.queue.addAll(newIds.map { paths.getValue(it) })
                HomeLaunchMpvShadow.playlistEntryIds.clear()
                newIds.forEachIndexed { index, id ->
                    HomeLaunchMpvShadow.playlistEntryIds[index] = id
                }
                if (was in newIds) HomeLaunchMpvShadow.playingIndex = newIds.indexOf(was)
            }
            if (!after) changeQueue()
            assertTrue(holder.itemView.performClick())
            if (after) {
                assertTrue(
                    "selection already ran or the outgoing write is waiting",
                    CandidateNativeShadow.selected.isNotEmpty() ||
                        entered.await(3, TimeUnit.SECONDS),
                )
                changeQueue()
            }
            release.complete(Unit)
            join("historyWriteJob")
            drain()
            val choices = CandidateNativeShadow.selected.toList()
            println(
                "BOUNDARY playlist change=$change afterPick=$after duplicate=$duplicate choices=$choices"
            )
            if (change == "remove" && !after)
                assertTrue(
                    "a removed entry cannot pick an unrelated movie",
                    choices.isEmpty() || choices.all { it == a },
                )
            else if (change == "remove")
                assertFalse(
                    "a removed pending row cannot select the following unrelated movie",
                    c in choices,
                )
            else assertEquals(listOf(b), choices)
        } finally {
            release.complete(Unit)
        }
    }

    @Test fun aReorderedRowKeepsItsDisplayedMovie() = row("move", false)

    @Test fun selectionWaitingForHistoryTracksTheSameMovieThroughReordering() = row("move", true)

    @Test fun removingTheDisplayedRowDoesNotSelectItsNewNeighbour() = row("remove", false)

    @Test fun removingAPendingSelectionDoesNotStartAnotherMovie() = row("remove", true)

    @Test fun aRemovedOccurrenceMustNotSilentlyChooseAnUnrelatedMovie() = row("remove", true, true)

    @Test fun selectingAnUnchangedRowStillOpensIt() = row("none", false)

    @Test fun aDelayedHistoryWriteStillOpensAnUnchangedRow() = row("none", true)
}
