#!/usr/bin/env python3
"""
Patch mpv-android's MPVActivity.kt to force portrait orientation.
Redroid virtual display cannot physically rotate; auto-orientation
causes the video surface to only occupy the top half of the screen.
"""
import os, re

f = os.path.expanduser("~/build/mpv-android/app/src/main/java/is/xyz/mpv/MPVActivity.kt")
with open(f, encoding='utf-8') as fh:
    src = fh.read()

# Replace updateOrientation: after the Android TV check, always return
# without changing orientation. This keeps the app in whatever native
# orientation the display has (portrait on Redroid), and mpv handles
# letterboxing via its own gpu renderer.
old_func = '''    private fun updateOrientation(initial: Boolean = false) {
        // screen orientation is fixed (Android TV)
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_SCREEN_PORTRAIT))
            return

        if (autoRotationMode != "auto") {
            if (!initial)
                return // don't reset at runtime
            requestedOrientation = when (autoRotationMode) {
                "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        if (initial || player.vid == -1)
            return

        val ratio = player.getVideoAspect()?.toFloat() ?: 0f
        if (ratio == 0f || ratio in (1f / ASPECT_RATIO_MIN) .. ASPECT_RATIO_MIN) {
            // video is square, let Android do what it wants
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            return
        }
        requestedOrientation = if (ratio > 1f)
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    }'''

new_func = '''    private fun updateOrientation(initial: Boolean = false) {
        // Always stay in device-native orientation. Redroid virtual displays
        // cannot physically rotate, so forcing sensorLandscape only makes
        // the video occupy the top half of the screen. mpv's gpu renderer
        // handles letterboxing correctly in any orientation.
        if (!initial)
            return
        requestedOrientation = when (autoRotationMode) {
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }'''

assert old_func in src, "Cannot find updateOrientation function"
src = src.replace(old_func, new_func, 1)

with open(f, 'w', encoding='utf-8') as fh:
    fh.write(src)
print("✓ updateOrientation patched - stays in portrait/unspecified")
