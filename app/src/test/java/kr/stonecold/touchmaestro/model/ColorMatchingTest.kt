package kr.stonecold.touchmaestro.model

import org.junit.Assert.*
import org.junit.Test

class ColorMatchingTest {
    @Test fun toleranceAppliesToEachChannel() {
        assertTrue(colorMatches(0x112233, 0x102034, 2))
        assertFalse(colorMatches(0x132233, 0x102034, 2))
    }
    @Test fun andOrAndMissingPixels() {
        val conditions = listOf(ColorCondition(TapPoint(1, 1), 0xff0000), ColorCondition(TapPoint(2, 2), 0x00ff00))
        val reader: (TapPoint) -> Int? = { if (it.x == 1) 0xff0000 else 0x123456 }
        assertEquals(false, conditionsMatch(conditions, ConditionMode.ALL, reader))
        assertEquals(true, conditionsMatch(conditions, ConditionMode.ANY, reader))
        assertNull(conditionsMatch(conditions, ConditionMode.ANY) { if (it.x == 1) 0xff0000 else null })
        assertEquals(true, conditionsMatch(emptyList(), ConditionMode.ALL) { null })
    }
}
