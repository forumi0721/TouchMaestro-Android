package kr.stonecold.touchmaestro.data

import kr.stonecold.touchmaestro.model.*
import org.junit.Assert.*
import org.junit.Test

class ProfileBackupTest {
    private val config = TapConfig(count = 2, intervalMs = 200, points = listOf(TapPoint(1, 2), TapPoint(3, 4)),
        mode = ProfileMode.ADVANCED, executionMode = ExecutionMode.REPEAT, repeatCount = 7, durationSeconds = 15, actions = listOf(
            WorkflowAction(type = ActionType.TEXT, text = "한글\n문장", delayMs = 4000000, conditionMode = ConditionMode.ANY, conditions = listOf(ColorCondition(TapPoint(4, 5), 0x123456, 9))),
            WorkflowAction(type = ActionType.SWIPE, start = TapPoint(10, 20), end = TapPoint(30, 40), durationMs = 500),
            WorkflowAction(type = ActionType.KEY, keyCode = 66),
            WorkflowAction(type = ActionType.PAUSE, conditions = listOf(ColorCondition(TapPoint(7, 8), 0xABCDEF, 5))),
        ))
    private val state = ProfileState(listOf(TapProfile("id", "기본", config)), "id")

    @Test fun roundTripPreservesWorkflowAndUnicode() {
        assertEquals(state.profiles, ProfileBackup.decode(ProfileBackup.encode(state)))
    }

    @Test fun oldBackupDefaultsToInfinite() {
        val old = org.json.JSONObject(ProfileBackup.encode(state))
        val profile = old.getJSONArray("profiles").getJSONObject(0)
        profile.remove("executionMode"); profile.remove("repeatCount"); profile.remove("durationSeconds")
        assertEquals(ExecutionMode.INFINITE, ProfileBackup.decode(old.toString()).single().config.executionMode)
    }

    @Test fun mergeRetainsOriginalsAndAvoidsDuplicateIdsAndNames() {
        val result = mergeRestoredProfiles(state, listOf(state.selected, state.selected)) { java.util.UUID.randomUUID().toString() }
        assertEquals(state.selected, result.profiles.first())
        assertEquals("id", result.selectedId)
        assertEquals(listOf("기본", "기본 (복원)", "기본 (복원 2)"), result.profiles.map { it.name })
        assertEquals(3, result.profiles.map { it.id }.distinct().size)
    }

    @Test fun rejectsWrongFormatAndInvalidContent() {
        val encoded = ProfileBackup.encode(state)
        assertThrows(Exception::class.java) { ProfileBackup.decode(encoded.replace("touch-maestro-profiles", "other")) }
        assertThrows(Exception::class.java) { ProfileBackup.decode(encoded.replace("\"tolerance\": 9", "\"tolerance\": 999")) }
        assertThrows(Exception::class.java) { ProfileBackup.decode(encoded.dropLast(5)) }
    }

    @Test fun reorderMovesSelectedAndKeepsSelection() {
        val profiles = listOf(TapProfile("a", "A", config), TapProfile("b", "B", config), TapProfile("c", "C", config))
        val middle = ProfileState(profiles, "b")
        assertEquals(listOf("b", "a", "c"), middle.moved(-1).profiles.map { it.id })
        assertEquals("b", middle.moved(1).selectedId)
        assertEquals(listOf("a", "c", "b"), middle.moved(1).profiles.map { it.id })
        assertEquals(middle, middle.moved(2))
        assertEquals(ProfileState(profiles, "a"), ProfileState(profiles, "a").moved(-1))
    }

    @Test fun conversionCopiesPointsAndIntervalWithoutMutatingOriginal() {
        val original = config.copy(mode = ProfileMode.SIMPLE, intervalMs = 4000000)
        val converted = original.simpleToAdvanced()
        assertEquals(ProfileMode.ADVANCED, converted.mode)
        assertEquals(original.points, converted.actions.map { it.start })
        assertTrue(converted.actions.all { it.type == ActionType.TAP && it.delayMs == 4000000L })
        assertEquals(config.actions, original.actions)
    }
}
