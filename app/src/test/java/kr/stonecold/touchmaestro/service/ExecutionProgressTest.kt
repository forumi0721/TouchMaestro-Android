package kr.stonecold.touchmaestro.service

import kr.stonecold.touchmaestro.model.ExecutionMode
import kr.stonecold.touchmaestro.model.TapConfig
import org.junit.Assert.*
import org.junit.Test

class ExecutionProgressTest {
    @Test fun cyclesRespectModeAndReset() {
        val progress = ExecutionProgress { 0 }
        val config = TapConfig(executionMode = ExecutionMode.REPEAT, repeatCount = 2)
        progress.completeCycle()
        assertFalse(progress.isComplete(config))
        assertTrue(progress.isComplete(config.copy(executionMode = ExecutionMode.ONCE)))
        progress.completeCycle()
        assertTrue(progress.isComplete(config))
        assertFalse(progress.isComplete(config.copy(executionMode = ExecutionMode.INFINITE)))
        progress.reset()
        assertFalse(progress.isComplete(config))
    }

    @Test fun durationExcludesPausedTime() {
        var time = 0L
        val progress = ExecutionProgress { time }
        val config = TapConfig(executionMode = ExecutionMode.DURATION, durationSeconds = 2)
        progress.setRunning(true)
        time = 1000
        progress.setRunning(false)
        time = 6000
        assertEquals(1000L, progress.remainingMs(config))
        progress.setRunning(true)
        time = 6999
        assertFalse(progress.isComplete(config))
        time = 7000
        assertTrue(progress.isComplete(config))
    }
}
