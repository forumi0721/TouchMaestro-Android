package kr.stonecold.touchmaestro.service

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.graphics.Bitmap
import android.view.Display
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
        @Volatile private var instance: TextInputService? = null
        suspend fun screenshot(): Bitmap? {
            repeat(3) { attempt ->
                val service = instance ?: return null
                val result = withTimeoutOrNull(3000) { withContext(Dispatchers.Main) {
                    suspendCancellableCoroutine { continuation ->
                        try { service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor, object : TakeScreenshotCallback {
                            override fun onSuccess(result: ScreenshotResult) {
                                val buffer = result.hardwareBuffer
                                val bitmap = try { Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false) } catch (_: IllegalArgumentException) { null } finally { buffer.close() }
                                if (continuation.isActive) continuation.resume(bitmap) else bitmap?.recycle()
                            }
                            override fun onFailure(errorCode: Int) { if (continuation.isActive) continuation.resume(null) }
                        }) } catch (_: SecurityException) { if (continuation.isActive) continuation.resume(null) }
                    }
                } }
                if (result != null) return result
                if (attempt < 2) delay(400)
            }
            return null
        }

        suspend fun insert(text: String): Boolean = withContext(Dispatchers.Main) {
            text.isNotEmpty() && instance?.insertAtFocus(text) == true
        }
    }
}

internal fun insertTextAtSelection(old: String, start: Int, end: Int, text: String): String? {
    if (start !in 0..old.length || end !in start..old.length) return null
    return old.substring(0, start) + text + old.substring(end)
}
