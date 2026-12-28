package kr.stonecold.touchmaestro.service

import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingPositionTest {
    @Test fun clampsToVisibleAreaAfterResizeOrRotation() {
        assertEquals(30 to 50, clampFloatingPosition(30, 50, 400, 800, 200, 100))
        assertEquals(200 to 700, clampFloatingPosition(500, 900, 400, 800, 200, 100))
        assertEquals(0 to 0, clampFloatingPosition(-20, -5, 100, 50, 200, 100))
    }
}
