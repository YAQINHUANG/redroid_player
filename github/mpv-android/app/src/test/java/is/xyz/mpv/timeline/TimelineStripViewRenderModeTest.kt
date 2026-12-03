package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineStripViewRenderModeTest {

    @Test
    fun fixedOff_preservesFingerprint_andSkipsTimelineContentDraw() {
        val view = TimelineStripView(ApplicationProvider.getApplicationContext())
        view.bindModel(TimelineCoordinateModel(120.0, 800f, 40f))
        view.layout(10, 20, 810, 140)
        val canvas = Canvas(Bitmap.createBitmap(800, 120, Bitmap.Config.ARGB_8888))

        view.setRenderMode(TimelineRenderMode.CANVAS_A)
        view.draw(canvas)
        val canvasFingerprint = view.layoutFingerprintForTest
        val canvasDrawCount = view.contentDrawCountForTest

        view.setRenderMode(TimelineRenderMode.RENDER_OFF_FIXED_LAYOUT)
        view.draw(canvas)

        assertEquals(canvasFingerprint, view.layoutFingerprintForTest)
        assertEquals(canvasDrawCount, view.contentDrawCountForTest)
        assertEquals(TimelineActualRenderer.OFF_FIXED_LAYOUT, view.lastActualRendererForTest)
    }

    @Test
    fun productOffGone_hidesView() {
        val view = TimelineStripView(ApplicationProvider.getApplicationContext())

        view.setRenderMode(TimelineRenderMode.PRODUCT_OFF_GONE)

        assertEquals(View.GONE, view.visibility)
    }

    @Test
    fun productOffGone_repeatedApply_restoresOriginalVisibility() {
        val view = TimelineStripView(ApplicationProvider.getApplicationContext())

        view.setRenderMode(TimelineRenderMode.PRODUCT_OFF_GONE)
        view.setRenderMode(TimelineRenderMode.PRODUCT_OFF_GONE)
        view.setRenderMode(TimelineRenderMode.CANVAS_A)

        assertEquals(View.VISIBLE, view.visibility)
    }

    @Test
    fun productOffGone_preservesVisibilityOwnedByController() {
        val view = TimelineStripView(ApplicationProvider.getApplicationContext())
        view.visibility = View.GONE

        view.setRenderMode(TimelineRenderMode.PRODUCT_OFF_GONE)
        view.setRenderMode(TimelineRenderMode.CANVAS_A)

        assertEquals(View.GONE, view.visibility)
    }

    @Test
    fun renderNodeRequest_recordsUnavailable_andUsesCanvasFallback() {
        val view = TimelineStripView(ApplicationProvider.getApplicationContext())
        view.bindModel(TimelineCoordinateModel(120.0, 800f, 40f))
        view.layout(0, 0, 800, 120)
        val canvas = Canvas(Bitmap.createBitmap(800, 120, Bitmap.Config.ARGB_8888))

        view.setRenderMode(TimelineRenderMode.RENDERNODE_B)
        view.draw(canvas)

        assertEquals(TimelineActualRenderer.RENDERNODE_B_UNAVAILABLE, view.lastActualRendererForTest)
        assertTrue(view.contentDrawCountForTest > 0)
    }

    @Test
    fun renderNodeFallback_recordsModeDrift_andBlocksCompleteSnapshot() {
        val view = TimelineStripView(ApplicationProvider.getApplicationContext())
        val metrics = TimelineMetrics()
        val identity = TimelineRunIdentity(
            runContextIdentity = TimelineRunContext.from("run-a"),
            expectedRepository = "YAQINHUANG/redroid_player",
            observedRepository = "YAQINHUANG/redroid_player",
            expectedBranch = "codex/tl-perf-01-stage1-20260903",
            observedBranch = "codex/tl-perf-01-stage1-20260903",
            expectedCompareBaseGitHead = "base",
            observedCompareBaseGitHead = "base",
            expectedScopeX = "scope-x",
            observedScopeX = "scope-x",
            expectedFreezeReference = "freeze",
            observedFreezeReference = "freeze",
            expectedReviewGitHead = "git-a",
            evidenceAuditGitHead = "git-a",
            apkBuildGitHead = "git-a",
            expectedSourceTreeIdentity = "tree-a",
            apkSourceTreeIdentity = "tree-a",
            apkRole = TimelineApkRole.TIMELINE_QA_SEAM,
            deviceIdHash = "device-a",
            sampleIdHash = "sample-a",
        )
        view.bindModel(TimelineCoordinateModel(120.0, 800f, 40f))
        view.layout(0, 0, 800, 120)
        view.attachMeasurement(metrics, null)
        val canvas = Canvas(Bitmap.createBitmap(800, 120, Bitmap.Config.ARGB_8888))

        assertTrue(metrics.start())
        view.setRenderMode(TimelineRenderMode.RENDERNODE_B)
        view.draw(canvas)
        assertTrue(metrics.stop())

        val snapshot = metrics.snapshot(identity)
        assertTrue(snapshot.modeDriftCount > 0)
        assertFalse(snapshot.complete)
    }
}
