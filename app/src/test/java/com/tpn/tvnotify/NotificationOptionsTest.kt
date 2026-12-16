package com.tpn.tvnotify

import android.view.Gravity
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationOptionsTest {
    @Test
    fun fontSizeFollowsTheClientMapping() {
        assertEquals(16f, NotificationOptions.fontSize("1"), 0f)
        assertEquals(24f, NotificationOptions.fontSize("2"), 0f)
        assertEquals(30f, NotificationOptions.fontSize("3"), 0f)
        assertEquals(20f, NotificationOptions.fontSize("0"), 0f)
    }

    @Test
    fun fontSizeDefaultsWhenMissingOrInvalid() {
        assertEquals(20f, NotificationOptions.fontSize(null), 0f)
        assertEquals(20f, NotificationOptions.fontSize("x"), 0f)
    }

    @Test
    fun positionFollowsTheClientMapping() {
        assertEquals(Gravity.BOTTOM or Gravity.RIGHT, NotificationOptions.position("0"))
        assertEquals(Gravity.BOTTOM or Gravity.LEFT, NotificationOptions.position("1"))
        assertEquals(Gravity.TOP or Gravity.RIGHT, NotificationOptions.position("2"))
        assertEquals(Gravity.TOP or Gravity.LEFT, NotificationOptions.position("3"))
        assertEquals(Gravity.CENTER, NotificationOptions.position("4"))
    }

    @Test
    fun positionDefaultsToBottomRight() {
        assertEquals(Gravity.BOTTOM or Gravity.RIGHT, NotificationOptions.position(null))
        assertEquals(Gravity.BOTTOM or Gravity.RIGHT, NotificationOptions.position("9"))
    }

    @Test
    fun alphaRunsFromOpaqueToTransparent() {
        assertEquals(255, NotificationOptions.alpha("1"))
        assertEquals(191, NotificationOptions.alpha("2"))
        assertEquals(127, NotificationOptions.alpha("3"))
        assertEquals(63, NotificationOptions.alpha("4"))
        assertEquals(0, NotificationOptions.alpha("5"))
    }

    @Test
    fun alphaClampsAndDefaults() {
        assertEquals(255, NotificationOptions.alpha(null))
        assertEquals(255, NotificationOptions.alpha("0"))
        assertEquals(0, NotificationOptions.alpha("99"))
    }

    @Test
    fun durationDefaultsAndClamps() {
        assertEquals(5L, NotificationOptions.durationSeconds(null))
        assertEquals(5L, NotificationOptions.durationSeconds("x"))
        assertEquals(20L, NotificationOptions.durationSeconds("20"))
        assertEquals(1L, NotificationOptions.durationSeconds("0"))
        assertEquals(86400L, NotificationOptions.durationSeconds("999999"))
    }
}
