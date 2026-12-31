package kr.stonecold.touchmaestro.root

import android.annotation.SuppressLint
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.reflect.Method

object InputInjectorMain {
    private const val INJECT_INPUT_EVENT_MODE_WAIT_FOR_FINISH = 2

    private var inputManager: Any? = null
    private var injectMethod: Method? = null

    @JvmStatic
    fun main(args: Array<String>) {
        if (!initInjector()) {
            println("ERR_INIT")
            System.out.flush()
            return
        }
        println("READY")
        System.out.flush()

        val reader = BufferedReader(InputStreamReader(System.`in`))
        while (true) {
            val line = reader.readLine() ?: break
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed == "quit") break
            val ok = runCatching { handleCommand(trimmed) }.getOrDefault(false)
            println(if (ok) "OK" else "ERR")
            System.out.flush()
        }
    }

    @SuppressLint("PrivateApi")
    private fun initInjector(): Boolean {
        val candidates = listOf(
            "android.hardware.input.InputManagerGlobal",
            "android.hardware.input.InputManager",
        )
        for (className in candidates) {
            val resolved = runCatching {
                val clazz = Class.forName(className)
                val getInstance = clazz.getMethod("getInstance")
                val instance = getInstance.invoke(null) ?: return@runCatching false
                val method = clazz.getMethod(
                    "injectInputEvent",
                    InputEvent::class.java,
                    Int::class.javaPrimitiveType,
                )
                inputManager = instance
                injectMethod = method
                true
            }.getOrDefault(false)
            if (resolved) return true
        }
        return false
    }

    private fun handleCommand(line: String): Boolean {
        val parts = line.split(' ')
        return when (parts.firstOrNull()) {
            "tap" -> {
                if (parts.size < 3) return false
                injectTap(parts[1].toFloat(), parts[2].toFloat())
            }
            "swipe" -> {
                if (parts.size < 6) return false
                injectSwipe(
                    parts[1].toFloat(),
                    parts[2].toFloat(),
                    parts[3].toFloat(),
                    parts[4].toFloat(),
                    parts[5].toLong().coerceAtLeast(1L),
                )
            }
            "key" -> {
                if (parts.size < 2) return false
                injectKey(parts[1].toInt().coerceIn(0, 1000))
            }
            else -> false
        }
    }

    private fun injectEvent(event: InputEvent): Boolean {
        val manager = inputManager ?: return false
        val method = injectMethod ?: return false
        return method.invoke(manager, event, INJECT_INPUT_EVENT_MODE_WAIT_FOR_FINISH) == true
    }

    private fun injectTap(x: Float, y: Float): Boolean {
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        val up = MotionEvent.obtain(downTime, downTime + 10L, MotionEvent.ACTION_UP, x, y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        return try {
            val d = injectEvent(down)
            val u = injectEvent(up)
            d && u
        } finally {
            down.recycle()
            up.recycle()
        }
    }

    private fun injectSwipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean {
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x1, y1, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        var ok = try {
            injectEvent(down)
        } finally {
            down.recycle()
        }
        if (!ok) return false

        var completed = false
        try {
            val stepMs = 16L
            val steps = (durationMs / stepMs).toInt().coerceAtLeast(1)
            for (i in 1..steps) {
                val fraction = i.toFloat() / steps.toFloat()
                val x = x1 + (x2 - x1) * fraction
                val y = y1 + (y2 - y1) * fraction
                val targetTime = downTime + (durationMs * i) / steps
                val sleepMs = targetTime - SystemClock.uptimeMillis()
                if (sleepMs > 0) Thread.sleep(sleepMs)
                val move = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, x, y, 0).apply {
                    source = InputDevice.SOURCE_TOUCHSCREEN
                }
                ok = try {
                    injectEvent(move)
                } finally {
                    move.recycle()
                }
                if (!ok) return false
            }

            val up = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x2, y2, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            return try {
                injectEvent(up).also { completed = it }
            } finally {
                up.recycle()
            }
        } finally {
            if (!completed) {
                val cancel = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, x1, y1, 0).apply {
                    source = InputDevice.SOURCE_TOUCHSCREEN
                }
                try {
                    try {
                        injectEvent(cancel)
                    } catch (_: Exception) {
                        // The input stream may already have been cancelled by the system.
                    }
                } finally {
                    cancel.recycle()
                }
            }
        }
    }

    private fun injectKey(keyCode: Int): Boolean {
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, 0, -1, 0, 0, InputDevice.SOURCE_KEYBOARD)
        val up = KeyEvent(now, now + 10L, KeyEvent.ACTION_UP, keyCode, 0, 0, -1, 0, 0, InputDevice.SOURCE_KEYBOARD)
        return injectEvent(down) && injectEvent(up)
    }
}
