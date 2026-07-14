package com.redroid.player.poc_libvlc

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.Test
import org.junit.runner.RunWith

/**
 * MainActivity 仪器测试。
 *
 * 基础测试（无媒体）：验证 Activity 启动、UI 交互不崩溃。
 * 播放测试（真实媒体）：需要 Redroid 192.168.192.159:5555 在线且 MediaStore URI 可访问，
 * 通过设备验证阶段手动执行，见文件末尾设备验证清单。
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class MainActivityTest {

    /**
     * 无 Intent 启动 Activity，验证 UI 正常加载不崩溃。
     */
    @Test
    fun activityLaunches_noIntent_showsUi() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assert(activity.findViewById<android.view.View>(R.id.surfaceView) != null)
                assert(activity.findViewById<android.view.View>(R.id.btnPlay) != null)
                assert(activity.findViewById<android.view.View>(R.id.btnPause) != null)
                assert(activity.findViewById<android.view.View>(R.id.btnStop) != null)
                assert(activity.findViewById<android.view.View>(R.id.btnSeek) != null)
            }
        }
    }

    /**
     * 无外部 URI 时点击 Play，验证回退到 TEST_FILE 路径不崩溃。
     * 若 TEST_FILE 不存在，应显示错误 Toast 而非崩溃。
     */
    @Test
    fun playButton_noIntent_doesNotCrash() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<android.widget.Button>(R.id.btnPlay).performClick()
            }
        }
    }

    /**
     * 点击 Pause 按钮不崩溃（无媒体时为 no-op）。
     */
    @Test
    fun pauseButton_doesNotCrash() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<android.widget.Button>(R.id.btnPause).performClick()
            }
        }
    }

    /**
     * 点击 Stop 按钮不崩溃（无媒体时为 no-op）。
     */
    @Test
    fun stopButton_doesNotCrash() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<android.widget.Button>(R.id.btnStop).performClick()
            }
        }
    }

    /**
     * 点击 Seek 按钮不崩溃（非播放时显示 Toast 提示）。
     */
    @Test
    fun seekButton_notPlaying_doesNotCrash() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<android.widget.Button>(R.id.btnSeek).performClick()
            }
        }
    }
}

// ===== 设备验证清单（需手动执行并记录证据） =====
//
// 运行条件：Redroid 192.168.192.159:5555 在线，MediaStore URI 可访问
//
// 1. 真实 MediaStore URI 播放：
//    adb shell am start -a android.intent.action.VIEW \
//      -d "content://media/external_primary/video/media/1000001093" \
//      -t "video/*" -n com.redroid.player.poc_libvlc/.MainActivity
//    验证：logcat 中出现 "handleIntent: uri=content://..." 和 "Event: Playing"
//
// 2. 首帧显示：截图确认画面非黑屏/绿屏
//
// 3. Pause/Stop/Resume：
//    - 点 Pause -> Home -> 返回 -> 应保持暂停
//    - 点 Stop -> Home -> 返回 -> 应保持停止
//    - 播放中 -> Home -> 返回 -> 应恢复播放
//
// 4. Seek：播放中点 Seek 30s，logcat 确认 TimeChanged 变化
//
// 5. Surface 重建：旋转屏幕（若支持），确认播放不中断
//
// 6. 错误回调：传入无效 URI，确认显示 Playback Error Toast
//
// 7. 硬解证据：logcat 确认解码器名，截图确认稳定帧，宿主 intel_gpu_top 确认 Video 引擎负载
