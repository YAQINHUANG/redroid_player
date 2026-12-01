package `is`.xyz.mpv.timeline

import android.os.SystemClock
import android.view.MotionEvent
import android.widget.GridLayout
import android.widget.PopupWindow
import android.widget.TextView
import `is`.xyz.mpv.R
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import `is`.xyz.mpv.player.SpeedPanelController
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],instrumentedPackages=["is.xyz.mpv.home"],shadows=[HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class])
class ReviewRatePreferenceTest {
    // libmpv snapshots a file-local option on its first change and restores that value on unload.
    // desktop/state-transitions.py confirms this for a later ordinary speed write as well.
    private class Rate {
        var value=1.0
        private var saved:Double?=null
        fun apply(events:List<List<String>>) {
            for(e in events){
                val name=if(e.first()=="set") e.getOrNull(1) else e.first()
                if(name!="speed" && name!="file-local-options/speed") continue
                val speed=e.last().toDouble()
                if(name=="file-local-options/speed" && saved==null) saved=value
                value=speed
            }
        }
        fun replace(){ saved?.let{value=it};saved=null }
    }
    private fun preset(hold: Boolean, choose: Boolean) =
        ReviewInputTransitionTest().screen(paused=true,realVideo=true,synchronousThumbnails=true) {
            val down=SystemClock.uptimeMillis()
            val rate=Rate()
            var consumed=0
            fun observe() { val e=events();rate.apply(e.drop(consumed));consumed=e.size }
            fun choosePreset(){
                h.activity.window.setContentView(h.binding.root)
                h.call("openSpeedPanel")
                val panel=h.value<SpeedPanelController>("speedPanel")
                val popup=ReflectionHelpers.getField<PopupWindow>(panel,"popup")
                val grid=popup.contentView.findViewById<GridLayout>(R.id.speedGrid)
                val view=(0 until grid.childCount).map{grid.getChildAt(it) as TextView}.single{it.text.toString().startsWith("1.5")}
                assertTrue(view.performClick());drain();observe()
                assertEquals(1.5,rate.value,.001)
            }
            if(hold) {
                touchVideo(down,0,MotionEvent.ACTION_DOWN,400f)
                main.idleFor(Duration.ofMillis(511));drain();observe()
                assertEquals(2.0,rate.value,.001)
            }
            if(hold) { touchVideo(down,540,MotionEvent.ACTION_UP,400f);drain();observe() }
            if(choose) choosePreset()
            val a=rate.value
            rate.replace();switchFile();drain();observe()
            println("RATE_PREFERENCE hold=$hold selected=$choose lastA=$a firstB="+rate.value+" writes="+events())
            val wanted=if(choose)1.5 else 1.0
            assertEquals("explicit speed preset on A",wanted,a,.001)
            assertEquals("selected preset must survive opening B",wanted,rate.value,.001)
        }
    @Test fun menuSelectionAfterCompletedHoldSurvivesReplacement()=preset(hold=true, choose=true)
    @Test fun menuSelectionWithoutTemporaryOverrideSurvivesReplacement()=preset(hold=false, choose=true)
    @Test fun completedHoldWithoutNewSelectionRestoresOriginalSpeed()=preset(hold=true, choose=false)
}
