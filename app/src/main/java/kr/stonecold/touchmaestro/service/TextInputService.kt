package kr.stonecold.touchmaestro.service

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.graphics.Bitmap
import android.util.Log
import android.view.Display
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ScreenshotOutcome(
    val bitmap: Bitmap?,
    val errorCode: Int? = null,
    val serviceDisconnected: Boolean = false,
)

class TextInputService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }

    private fun insertAtFocus(text: String): Boolean {
        val node = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (!node.isEditable || node.isPassword) return false
        val old = if (node.isShowingHintText) "" else node.text?.toString().orEmpty()
        val start = node.textSelectionStart.let { if (it < 0 && old.isEmpty()) 0 else it }
        val end = node.textSelectionEnd.let { if (it < 0 && old.isEmpty()) 0 else it }
        val updated = insertTextAtSelection(old, start, end, text) ?: return false
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updated) }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
        val position = start + text.length
        val selection = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, position)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, position)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selection)
        return true
    }

    companion object {
        private const val TAG = "TouchMaestro"
        @Volatile private var instance: TextInputService? = null

        suspend fun screenshot(): Bitmap? = screenshotWithResult().bitmap

        suspend fun screenshotWithResult(): ScreenshotOutcome {
            var lastErrorCode: Int? = null
            repeat(3) { attempt ->
                val service = instance
                if (service == null) {
                    Log.w(TAG, "takeScreenshot skipped: accessibility service not connected (attempt=$attempt)")
                    return ScreenshotOutcome(bitmap = null, serviceDisconnected = true)
                }
                val result = withTimeoutOrNull(3000) {
                    withContext(Dispatchers.Main) {
                        suspendCancellableCoroutine { continuation ->
                            try {
                                service.takeScreenshot(
                                    Display.DEFAULT_DISPLAY,
                                    service.mainExecutor,
                                    object : TakeScreenshotCallback {
                                        override fun onSuccess(result: ScreenshotResult) {
                                            val buffer = result.hardwareBuffer
                                            val bitmap = try {
                                                Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                                                    ?.copy(Bitmap.Config.ARGB_8888, false)
                                            } catch (e: IllegalArgumentException) {
                                                Log.w(TAG, "takeScreenshot buffer copy failed (attempt=$attempt)", e)
                                                null
                                            } finally {
                                                buffer.close()
                                            }
                                            if (continuation.isActive) {
                                                continuation.resume(ScreenshotOutcome(bitmap = bitmap))
                                            } else {
                                                bitmap?.recycle()
                                            }
                                        }

                                        override fun onFailure(errorCode: Int) {
                                            Log.w(TAG, "takeScreenshot failed: errorCode=$errorCode (attempt=$attempt)")
                                            if (continuation.isActive) {
                                                continuation.resume(ScreenshotOutcome(bitmap = null, errorCode = errorCode))
                                            }
                                        }
                                    },
                                )
                            } catch (e: SecurityException) {
                                Log.w(TAG, "takeScreenshot SecurityException (attempt=$attempt)", e)
                                if (continuation.isActive) {
                                    continuation.resume(
                                        ScreenshotOutcome(
                                            bitmap = null,
                                            errorCode = ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
                if (result == null) {
                    Log.w(TAG, "takeScreenshot timed out (attempt=$attempt)")
                    lastErrorCode = null
                } else if (result.bitmap != null) {
                    return result
                } else {
                    lastErrorCode = result.errorCode
                    if (!shouldRetryScreenshot(result.errorCode)) {
                        return result
                    }
                }
                if (attempt < 2) delay(screenshotRetryDelayMs(lastErrorCode, attempt))
            }
            return ScreenshotOutcome(bitmap = null, errorCode = lastErrorCode)
        }

        suspend fun insert(text: String): Boolean = withContext(Dispatchers.Main) {
            text.isNotEmpty() && instance?.insertAtFocus(text) == true
        }
    }
}

internal fun shouldRetryScreenshot(errorCode: Int?): Boolean =
    errorCode != AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS &&
        errorCode != AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW

internal fun screenshotRetryDelayMs(errorCode: Int?, attempt: Int): Long =
    if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) 1050L else 400L

internal fun insertTextAtSelection(old: String, start: Int, end: Int, text: String): String? {
    if (start !in 0..old.length || end !in start..old.length) return null
    return old.substring(0, start) + text + old.substring(end)
}
