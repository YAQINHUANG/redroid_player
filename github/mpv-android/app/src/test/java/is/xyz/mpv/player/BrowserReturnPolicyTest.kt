package `is`.xyz.mpv.player

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.MPVActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrowserReturnPolicyTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun `有效浏览器来源生成复用目标并规范父路径`() {
        val source = Intent().apply {
            putExtra(MPVActivity.EXTRA_RETURN_TO_BROWSER, true)
            putExtra(MPVActivity.EXTRA_RETURN_ROOT_ID, 7L)
            putExtra(MPVActivity.EXTRA_RETURN_PARENT_PATH, "/Movies/Season 1/")
        }

        val target = BrowserReturnPolicy.from(source)
        assertEquals(BrowserReturnTarget(7L, "Movies/Season 1"), target)

        val intent = BrowserReturnPolicy.intent(context, target!!)
        assertEquals(7L, intent.getLongExtra("extra_root_id", -1L))
        assertEquals("Movies/Season 1", intent.getStringExtra("extra_initial_path"))
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_REORDER_TO_FRONT) != 0)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0)
        assertFalse((intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP) != 0)
    }

    @Test
    fun `没有返回标记或非法目标不启动浏览器`() {
        assertNull(BrowserReturnPolicy.from(Intent()))
        assertNull(
            BrowserReturnPolicy.from(
                Intent().apply {
                    putExtra(MPVActivity.EXTRA_RETURN_TO_BROWSER, true)
                    putExtra(MPVActivity.EXTRA_RETURN_ROOT_ID, 0L)
                },
            ),
        )
        assertNull(
            BrowserReturnPolicy.from(
                Intent().apply {
                    putExtra(MPVActivity.EXTRA_RETURN_TO_BROWSER, true)
                    putExtra(MPVActivity.EXTRA_RETURN_ROOT_ID, 7L)
                    putExtra(MPVActivity.EXTRA_RETURN_PARENT_PATH, "Movies/../secret")
                },
            ),
        )
    }

    @Test
    fun `空父路径表示根目录`() {
        val target = BrowserReturnPolicy.from(
            Intent().apply {
                putExtra(MPVActivity.EXTRA_RETURN_TO_BROWSER, true)
                putExtra(MPVActivity.EXTRA_RETURN_ROOT_ID, 7L)
            },
        )

        assertEquals(BrowserReturnTarget(7L, ""), target)
    }
}
