package kr.stonecold.touchmaestro.service

import android.accessibilityservice.AccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenshotRetryTest {
    @Test
    fun rateLimitErrorWaitsAtLeastOneSecond() {
        val delay = screenshotRetryDelayMs(
            AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT,
            attempt = 0,
        )
        assertTrue(delay >= 1000L)
        assertEquals(1050L, delay)
    }

    @Test
    fun otherTransientErrorsWaitDefaultDelay() {
        assertEquals(400L, screenshotRetryDelayMs(AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR, attempt = 0))
        assertEquals(400L, screenshotRetryDelayMs(null, attempt = 0))
    }

    @Test
    fun nonRetryableErrorsStopRetrying() {
        assertFalse(shouldRetryScreenshot(AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS))
        assertFalse(shouldRetryScreenshot(AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW))
        assertTrue(shouldRetryScreenshot(AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT))
        assertTrue(shouldRetryScreenshot(AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR))
        assertTrue(shouldRetryScreenshot(null))
    }
}
