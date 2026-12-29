package kr.stonecold.touchmaestro.service

import kr.stonecold.touchmaestro.model.ExecutionMode
import kr.stonecold.touchmaestro.model.TapConfig

/** Tracks completed cycles and active time, excluding pauses. */
internal class ExecutionProgress(private val now: () -> Long) {
    private var cycles = 0L
    private var elapsed = 0L
    private var startedAt: Long? = null

    @Synchronized fun reset() { cycles = 0; elapsed = 0; startedAt = null }
    @Synchronized fun setRunning(running: Boolean) {
        val start = startedAt
        if (running && start == null) startedAt = now()
        if (!running && start != null) { elapsed += (now() - start).coerceAtLeast(0); startedAt = null }
    }
    @Synchronized fun completeCycle() { cycles++ }
    @Synchronized fun remainingMs(config: TapConfig): Long {
        val active = elapsed + (startedAt?.let { (now() - it).coerceAtLeast(0) } ?: 0)
        return (config.durationSeconds.toLong() * 1000 - active).coerceAtLeast(0)
    }
    @Synchronized fun isComplete(config: TapConfig): Boolean = when (config.executionMode) {
        ExecutionMode.INFINITE -> false
        ExecutionMode.REPEAT -> cycles >= config.repeatCount
        ExecutionMode.ONCE -> cycles >= 1
        ExecutionMode.DURATION -> remainingMs(config) == 0L
    }
}
