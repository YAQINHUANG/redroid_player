package `is`.xyz.mpv.timeline

import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.data.RecentPlaybackRecorder
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],instrumentedPackages=["is.xyz.mpv.home"],shadows=[HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class])
class ReviewCheckpointOrderingTest {
    private val fixture=ReviewInputTransitionTest()
    private val path="/storage/emulated/0/Movies/owned.mkv"
    private val uri="file://"+path
    private class Records(blockRead: Boolean=false, blockWrite: Boolean=false): RecentDao {
        val rows=ConcurrentHashMap<String,RecentEntity>()
        val readStarted=CountDownLatch(1)
        val writeStarted=CountDownLatch(1)
        val releaseRead=CompletableDeferred<Unit>()
        val releaseWrite=CompletableDeferred<Unit>()
        private val slowRead=AtomicBoolean(blockRead)
        private val slowWrite=AtomicBoolean(blockWrite)
        override suspend fun getByUri(uri:String):RecentEntity? {
            if(slowRead.compareAndSet(true,false)) { readStarted.countDown(); releaseRead.await() }
            return rows[uri]
        }
        override suspend fun insert(item:RecentEntity):Long {
            if(slowWrite.compareAndSet(true,false)) { writeStarted.countDown(); releaseWrite.await() }
            rows[item.uri]=item
            return 1L
        }
        override suspend fun getRecent(limit:Int)=rows.values.toList().take(limit)
        override suspend fun deleteByUri(uri:String)=if(rows.remove(uri)==null)0 else 1
    }
    private fun ReviewInputTransitionTest.Screen.useRecords(records:Records) {
        records.rows[uri]=RecentEntity(uri=uri,title="owned",position=45_000,duration=120_000,lastPlayed=1L)
        h.set("recentPlaybackRecorder\$delegate",lazyOf(RecentPlaybackRecorder(records)))
        h.activity.intent=Intent(Intent.ACTION_VIEW,Uri.parse(uri))
    }
    private fun ReviewInputTransitionTest.Screen.startEntry() {
        HomeLaunchMpvShadow.currentPath=path
        request(2,true)
        h.activity.eventStartFile(2L)
        assertEquals(2L,files.playing()?.entryId)
        assertTrue(files.playing()!!.admitted)
    }
    private fun ReviewInputTransitionTest.Screen.joinJob(name:String) {
        runBlocking { h.value<Job?>(name)?.join() }
        drain()
    }
    private fun startup(first:String,early:Boolean) = fixture.screen(paused=true,synchronousThumbnails=true) {
        val records=Records(blockRead=true)
        try {
            useRecords(records); startEntry()
            assertTrue(records.readStarted.await(3,TimeUnit.SECONDS))
            h.activity.eventProperty("duration/full",120.0)
            HomeLaunchMpvShadow.position=0.0
            if(early) h.activity.eventPlaybackEntry(2,MpvEvent.MPV_EVENT_FILE_LOADED)
            if(first=="timer") main.idleFor(Duration.ofMillis(5_100))
            h.activity.eventProperty("time-pos/full",if(first=="timer")6.0 else 0.0)
            if(first=="pause") h.activity.eventProperty("pause",true)
            joinJob("historyWriteJob")
            records.releaseRead.complete(Unit);joinJob("historyQueryJob")
            if(!early) h.activity.eventPlaybackEntry(2,MpvEvent.MPV_EVENT_FILE_LOADED)
            drain()
            val seeks=events().filter{it.first()=="seek"}
            println("HISTORY_READ writer=$first earlyLoaded=$early row="+records.rows[uri]+" seeks="+seeks)
            assertEquals("saved 45 s must survive until startup resume decides",45_000L,records.rows[uri]!!.position)
            assertEquals(listOf(listOf("seek","45.0","absolute+exact")),seeks)
        } finally { records.releaseRead.complete(Unit); records.releaseWrite.complete(Unit) }
    }
    @Test fun initialPauseCannotEraseResumeWhileReadIsPending()=startup("pause",true)
    @Test fun initialPauseBeforeLoadedCannotEraseResume()=startup("pause",false)
    @Test fun periodicPositionCannotEraseResumeWhileReadIsPending()=startup("timer",true)
    @Test fun periodicPositionBeforeLoadedCannotEraseResume()=startup("timer",false)
    @Test fun pendingReadWithoutAnEarlyWriteRestoresHistory()=startup("none",true)
    @Test fun lateLoadedWithoutAnEarlyWriteRestoresHistory()=startup("none",false)

    private fun exitCheckpoint(entryPoint:String,position:String)=fixture.screen(paused=true,synchronousThumbnails=true) {
        val records=Records()
        useRecords(records);startEntry();joinJob("historyQueryJob")
        if(position!="unknown") {
            h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_FILE_LOADED)
            drain()
            h.activity.eventProperty("duration/full",120.0)
            h.activity.eventProperty("time-pos/full",12.0)
            HomeLaunchMpvShadow.position=12.0
            media.onSeekTo(75_000);drain();positionIs(75.0)
            if(position=="delivered") h.activity.eventProperty("time-pos/full",75.0)
        } else {
            HomeLaunchMpvShadow.duration = 0.0
            HomeLaunchMpvShadow.position = -1.0
            assertTrue("No position from new entry", cache.position < 0)
        }
        if(entryPoint=="close") h.call("onBackPressedImpl")
        else if(entryPoint=="replace") {
            h.set("hasSubmittedPlayback",true)
            h.call("onNewIntent",Intent(Intent.ACTION_VIEW,Uri.parse("file:///storage/emulated/0/Movies/next.mkv")))
        } else {
            HomeLaunchMpvShadow.queue.add("A.mkv"); HomeLaunchMpvShadow.queue.add("B.mkv")
            media.onSkipToNext()
        }
        joinJob("historyWriteJob")
        val row=records.rows[uri]!!
        println("HISTORY_EXIT action=$entryPoint position=$position row="+row.position+"/"+row.duration)
        assertEquals("stored checkpoint action=$entryPoint source=$position",if(position=="unknown")45_000L else 75_000L,row.position)
        assertEquals(120_000L,row.duration)
    }
    @Test fun closeBeforeFirstPositionPreservesResume()=exitCheckpoint("close","unknown")
    @Test fun replaceBeforeFirstPositionPreservesResume()=exitCheckpoint("replace","unknown")
    @Test fun nextBeforeFirstPositionPreservesResume()=exitCheckpoint("next","unknown")
    @Test fun closeAfterAppliedSeekPersistsNativePosition()=exitCheckpoint("close","late")
    @Test fun replaceAfterAppliedSeekPersistsNativePosition()=exitCheckpoint("replace","late")
    @Test fun nextAfterAppliedSeekPersistsNativePosition()=exitCheckpoint("next","late")
    @Test fun closeAfterReportedSeekPersistsPosition()=exitCheckpoint("close","delivered")
    @Test fun replaceAfterReportedSeekPersistsPosition()=exitCheckpoint("replace","delivered")
    @Test fun nextAfterReportedSeekPersistsPosition()=exitCheckpoint("next","delivered")

    private fun oppositeSkips(firstNext:Boolean,acknowledge:Boolean)=fixture.screen(paused=true,synchronousThumbnails=true) {
        val records=Records(blockWrite=true)
        try {
            useRecords(records)
            h.call("beginHistorySession",path);joinJob("historyQueryJob")
            h.activity.eventPlaybackEntry(1, MpvEvent.MPV_EVENT_FILE_LOADED)
            drain()
            media.onSeekTo(12_000)
            drain()
            HomeLaunchMpvShadow.queue.addAll(listOf("left","center","right"))
            HomeLaunchMpvShadow.playingIndex=1
            if(firstNext) media.onSkipToNext() else media.onSkipToPrevious()
            assertTrue("first navigation waits for checkpoint",records.writeStarted.await(3,TimeUnit.SECONDS))
            if(firstNext) media.onSkipToPrevious() else media.onSkipToNext()
            val latest=if(firstNext)0 else 2
            assertEquals("newer navigation executed before the older async write",latest,HomeLaunchMpvShadow.playingIndex)
            if(acknowledge) h.activity.eventEndFile(1,MpvEvent.MPV_END_FILE_REASON_STOP,0,0)
            records.releaseWrite.complete(Unit);joinJob("historyWriteJob")
            println("NAV_HISTORY firstNext=$firstNext acknowledged=$acknowledge latest=$latest events="+events())
            assertEquals("delayed older command must not undo the newer navigation",latest,HomeLaunchMpvShadow.playingIndex)
        } finally {records.releaseWrite.complete(Unit);records.releaseRead.complete(Unit)}
    }
    @Test fun olderNextCannotUndoLaterPreviousWhileAckIsPending()=oppositeSkips(true,false)
    @Test fun olderPreviousCannotUndoLaterNextWhileAckIsPending()=oppositeSkips(false,false)
    @Test fun acknowledgedPreviousCancelsDelayedNext()=oppositeSkips(true,true)
    @Test fun acknowledgedNextCancelsDelayedPrevious()=oppositeSkips(false,true)

    @Test fun hardwareNavigationWaitsForCheckpointInBothDirections() {
        for ((key, index) in listOf(KeyEvent.KEYCODE_MEDIA_PREVIOUS to 0, KeyEvent.KEYCODE_MEDIA_NEXT to 2)) {
            fixture.screen(paused = true, synchronousThumbnails = true) {
                val records = Records(blockWrite = true)
                try {
                    useRecords(records)
                    startEntry()
                    joinJob("historyQueryJob")
                    h.activity.eventPlaybackEntry(2L, MpvEvent.MPV_EVENT_FILE_LOADED)
                    drain()
                    media.onSeekTo(12_000)
                    drain()
                    HomeLaunchMpvShadow.queue.addAll(listOf("left", "center", "right"))
                    HomeLaunchMpvShadow.playingIndex = 1
                    assertTrue(h.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key)))
                    assertTrue(records.writeStarted.await(3, TimeUnit.SECONDS))
                    assertEquals(1, HomeLaunchMpvShadow.playingIndex)
                    records.releaseWrite.complete(Unit)
                    joinJob("historyWriteJob")
                    assertEquals(index, HomeLaunchMpvShadow.playingIndex)
                    assertTrue(listOf("playlist-play-index", index.toString()) in events())
                } finally {
                    records.releaseWrite.complete(Unit)
                }
            }
        }
    }
}
