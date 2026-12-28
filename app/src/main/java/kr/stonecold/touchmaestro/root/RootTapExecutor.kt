package kr.stonecold.touchmaestro.root

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.BufferedWriter
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter

class RootTapExecutor(private val apkPath: String? = null) {
    @Volatile private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null
    private var useDaemon = false
    private var daemonFailed = false

    @Synchronized
    fun ensureStarted(): Boolean {
        if (process?.isAlive == true && writer != null) return true
        close()
        if (apkPath != null && !daemonFailed) {
            if (startDaemon(apkPath)) return true
            daemonFailed = true
            close()
        }
        return startShell()
    }

    private fun startDaemon(sourceDir: String): Boolean = try {
        val escaped = sourceDir.replace("'", "'\\''")
        val cmd = "CLASSPATH='$escaped' app_process /system/bin kr.stonecold.touchmaestro.root.InputInjectorMain"
        val proc = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
        val w = BufferedWriter(OutputStreamWriter(proc.outputStream))
        val r = BufferedReader(InputStreamReader(proc.inputStream))
        val ready = r.readLine()
        if (ready == "READY") {
            process = proc
            writer = w
            reader = r
            useDaemon = true
            true
        } else {
            proc.destroy()
            false
        }
    } catch (_: Exception) {
        false
    }

    private fun startShell(): Boolean = try {
        val proc = ProcessBuilder("su").redirectErrorStream(true).start()
        process = proc
        writer = BufferedWriter(OutputStreamWriter(proc.outputStream))
        reader = BufferedReader(InputStreamReader(proc.inputStream))
        useDaemon = false
        true
    } catch (_: Exception) {
        close()
        false
    }

    fun tap(x: Int, y: Int): Boolean =
        execute(daemonCommand = "tap $x $y", shellCommand = "input tap $x $y")

    fun key(keyCode: Int): Boolean {
        val code = keyCode.coerceIn(0, 1000)
        return execute(daemonCommand = "key $code", shellCommand = "input keyevent $code")
    }

    fun swipe(x: Int, y: Int, endX: Int, endY: Int, duration: Long): Boolean =
        execute(
            daemonCommand = "swipe $x $y $endX $endY $duration",
            shellCommand = "input swipe $x $y $endX $endY $duration",
        )

    @Synchronized
    private fun execute(daemonCommand: String, shellCommand: String): Boolean {
        if (!ensureStarted()) return false
        if (useDaemon) {
            val ok = try {
                writer?.apply {
                    write("$daemonCommand\n")
                    flush()
                }
                val line = reader?.readLine()
                if (line == null) {
                    close()
                    daemonFailed = true
                    null
                } else {
                    line == "OK"
                }
            } catch (_: Exception) {
                close()
                daemonFailed = true
                null
            }
            if (ok != null) return ok
            if (!startShell()) return false
        }
        return try {
            writer?.apply {
                write("$shellCommand; echo __ROOT_TAPPER_RESULT__\$?\n")
                flush()
            }
            var line: String?
            do {
                line = reader?.readLine() ?: return false
            } while (!line.startsWith("__ROOT_TAPPER_RESULT__"))
            line == "__ROOT_TAPPER_RESULT__0"
        } catch (_: Exception) {
            close()
            false
        }
    }

    fun screenshot(): Bitmap? {
        var proc: Process? = null
        return try {
            proc = ProcessBuilder("su", "-c", "screencap -p").start()
            val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val bitmap = BitmapFactory.decodeStream(proc.inputStream, null, options)
            val exitCode = proc.waitFor()
            if (exitCode != 0) {
                Log.w("TouchMaestro", "root screencap failed with exitCode=$exitCode")
                bitmap?.recycle()
                null
            } else {
                bitmap
            }
        } catch (e: Exception) {
            Log.w("TouchMaestro", "root screencap failed", e)
            null
        } finally {
            proc?.destroy()
        }
    }

    fun close() {
        val proc = process
        process = null
        writer = null
        reader = null
        useDaemon = false
        try {
            proc?.destroy()
        } catch (_: Exception) {
        }
    }
}
