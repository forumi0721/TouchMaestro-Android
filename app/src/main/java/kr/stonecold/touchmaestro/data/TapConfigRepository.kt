package kr.stonecold.touchmaestro.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kr.stonecold.touchmaestro.model.TapConfig
import kr.stonecold.touchmaestro.model.TapPoint
import kr.stonecold.touchmaestro.model.ExecutionMode
import kr.stonecold.touchmaestro.model.FailureAction
import kr.stonecold.touchmaestro.model.ProfileMode
import kr.stonecold.touchmaestro.model.ActionType
import kr.stonecold.touchmaestro.model.WorkflowAction
import kr.stonecold.touchmaestro.model.ColorCondition
import kr.stonecold.touchmaestro.model.ConditionMode
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class TapProfile(val id: String, val name: String, val config: TapConfig)
data class ProfileState(val profiles: List<TapProfile>, val selectedId: String) {
    val selected: TapProfile get() = profiles.first { it.id == selectedId }

    fun moved(delta: Int): ProfileState {
        val from = profiles.indexOfFirst { it.id == selectedId }
        val to = from + delta
        if (from < 0 || to !in profiles.indices || delta !in listOf(-1, 1)) return this
        val reordered = profiles.toMutableList()
        reordered.add(to, reordered.removeAt(from))
        return copy(profiles = reordered)
    }
}

class TapConfigRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("root_tapper_prefs", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<ProfileState> = _state.asStateFlow()
    private val _config = MutableStateFlow(_state.value.selected.config)
    val config: StateFlow<TapConfig> = _config.asStateFlow()

    fun reload() { publish(loadState()) }

    fun selectProfile(id: String) {
        val state = loadState()
        if (state.profiles.any { it.id == id }) save(state.copy(selectedId = id))
    }

    fun addProfile(name: String): Boolean {
        val state = loadState()
        val trimmed = name.trim()
        if (trimmed.isEmpty() || state.profiles.any { it.name.equals(trimmed, ignoreCase = true) }) return false
        val profile = TapProfile(UUID.randomUUID().toString(), trimmed, state.selected.config)
        save(ProfileState(state.profiles + profile, profile.id))
        return true
    }

    fun renameSelectedProfile(name: String): Boolean {
        val state = loadState()
        val trimmed = name.trim()
        if (trimmed.isEmpty() || state.profiles.any { it.id != state.selectedId && it.name.equals(trimmed, ignoreCase = true) }) return false
        if (state.selected.name == trimmed) return true
        save(state.copy(profiles = state.profiles.map {
            if (it.id == state.selectedId) it.copy(name = trimmed) else it
        }))
        return true
    }

    fun duplicateSelectedProfile(name: String): Boolean {
        val state = loadState()
        val trimmed = name.trim()
        if (trimmed.isEmpty() || state.profiles.any { it.name.equals(trimmed, ignoreCase = true) }) return false
        val copy = TapProfile(id = java.util.UUID.randomUUID().toString(), name = trimmed, config = state.selected.config)
        save(state.copy(selectedId = copy.id, profiles = state.profiles + copy))
        return true
    }

    fun moveSelectedProfile(delta: Int) {
        val state = loadState()
        val reordered = state.moved(delta)
        if (reordered != state) save(reordered)
    }

    fun exportBackup(): String = ProfileBackup.encode(loadState())

    fun restoreProfiles(imported: List<TapProfile>): Int {
        require(imported.isNotEmpty())
        save(mergeRestoredProfiles(loadState(), imported))
        return imported.size
    }

    fun deleteSelectedProfile() {
        val state = loadState()
        if (state.profiles.size <= 1) return
        val remaining = state.profiles.filterNot { it.id == state.selectedId }
        save(ProfileState(remaining, remaining.first().id))
    }

    fun updateConfig(newConfig: TapConfig, profileId: String = loadState().selectedId) {
        val state = loadState()
        if (state.profiles.none { it.id == profileId }) return
        val count = newConfig.count.coerceIn(1, TapConfig.MAX_POINTS)
        val points = List(count) { newConfig.points.getOrElse(it) { TapConfig.defaultPoint(it) } }
        val sanitized = newConfig.copy(count = count, intervalMs = newConfig.intervalMs.coerceAtLeast(10), points = points, repeatCount = newConfig.repeatCount.coerceAtLeast(1), durationSeconds = newConfig.durationSeconds.coerceAtLeast(1), failureSleepMs = newConfig.failureSleepMs.coerceAtLeast(100))
        save(state.copy(profiles = state.profiles.map {
            if (it.id == profileId) it.copy(config = sanitized) else it
        }))
    }

    private fun publish(state: ProfileState) {
        _state.value = state
        _config.value = state.selected.config
    }

    private fun save(state: ProfileState) {
        val profiles = JSONArray()
        state.profiles.forEach { profile ->
            val points = JSONArray()
            profile.config.points.forEach { points.put(JSONObject().put("x", it.x).put("y", it.y)) }
            val actions = JSONArray()
            profile.config.actions.forEach { a ->
                val conditions = JSONArray()
                a.conditions.forEach { c -> conditions.put(JSONObject().put("x", c.point.x).put("y", c.point.y).put("color", c.color).put("tolerance", c.tolerance)) }
                actions.put(JSONObject().put("type", a.type.name).put("x", a.start.x).put("y", a.start.y).put("endX", a.end.x).put("endY", a.end.y).put("duration", a.durationMs).put("delay", a.delayMs).put("keyCode", a.keyCode).put("text", a.text).put("conditionMode", a.conditionMode.name).put("conditions", conditions))
            }
            profiles.put(JSONObject().put("mode", profile.config.mode.name).put("actions", actions).put("id", profile.id).put("name", profile.name)
                .put("executionMode", profile.config.executionMode.name).put("repeatCount", profile.config.repeatCount).put("durationSeconds", profile.config.durationSeconds)
                .put("failureAction", profile.config.failureAction.name).put("failureSleepMs", profile.config.failureSleepMs)
                .put("count", profile.config.count).put("interval", profile.config.intervalMs).put("points", points))
        }
        prefs.edit {
            putString("profiles", profiles.toString())
            putString("selected_profile", state.selectedId)
        }
        publish(state)
    }

    private fun loadState(): ProfileState {
        val profiles = runCatching {
            val array = JSONArray(prefs.getString("profiles", null) ?: "[]")
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                val count = item.getInt("count").coerceIn(1, TapConfig.MAX_POINTS)
                val points = item.getJSONArray("points")
                TapProfile(item.getString("id"), item.getString("name"), TapConfig(count,
                    item.getLong("interval").coerceAtLeast(10), List(count) { i ->
                        val point = points.optJSONObject(i)
                        val fallback = TapConfig.defaultPoint(i)
                        TapPoint(point?.optInt("x", fallback.x) ?: fallback.x, point?.optInt("y", fallback.y) ?: fallback.y)
                    },
                    mode = runCatching { ProfileMode.valueOf(item.optString("mode")) }.getOrDefault(ProfileMode.SIMPLE),
                    actions = item.optJSONArray("actions")?.let { actions -> List(actions.length()) { i ->
                        val a = actions.getJSONObject(i)
                        WorkflowAction(runCatching { ActionType.valueOf(a.optString("type")) }.getOrDefault(ActionType.TAP), TapPoint(a.optInt("x"), a.optInt("y")), TapPoint(a.optInt("endX"), a.optInt("endY")), a.optLong("duration", 300).coerceIn(1, 60000), a.optLong("delay", 100).coerceAtLeast(0), a.optInt("keyCode", 4).coerceIn(0, 1000), a.optString("text", ""),
                            runCatching { ConditionMode.valueOf(a.optString("conditionMode")) }.getOrDefault(ConditionMode.ALL),
                            a.optJSONArray("conditions")?.let { c -> List(c.length()) { j -> c.getJSONObject(j).let { ColorCondition(TapPoint(it.optInt("x"), it.optInt("y")), it.optInt("color") and 0xffffff, it.optInt("tolerance").coerceIn(0, 255)) } } } ?: emptyList())
                    } } ?: listOf(WorkflowAction()),
                    executionMode = runCatching { ExecutionMode.valueOf(item.optString("executionMode")) }.getOrDefault(ExecutionMode.INFINITE),
                    repeatCount = item.optInt("repeatCount", 2).coerceAtLeast(1),
                    durationSeconds = item.optInt("durationSeconds", 60).coerceAtLeast(1),
                    failureAction = runCatching { FailureAction.valueOf(item.optString("failureAction")) }.getOrDefault(FailureAction.STOP),
                    failureSleepMs = item.optLong("failureSleepMs", 1000L).coerceAtLeast(100)))
            }
        }.getOrDefault(emptyList())
        if (profiles.isNotEmpty()) {
            val selected = prefs.getString("selected_profile", null)
            return ProfileState(profiles, profiles.firstOrNull { it.id == selected }?.id ?: profiles.first().id)
        }
        val oldCount = if (prefs.getString("mode", "THREE") == "SIX") 6 else 3
        val count = prefs.getInt("count", oldCount).coerceIn(1, TapConfig.MAX_POINTS)
        val points = List(count) { index ->
            val default = TapConfig.defaultPoint(index)
            TapPoint(prefs.getInt("point_x_$index", default.x), prefs.getInt("point_y_$index", default.y))
        }
        val profile = TapProfile("default", "기본", TapConfig(count, prefs.getLong("interval_ms", 100).coerceAtLeast(10), points))
        return ProfileState(listOf(profile), profile.id)
    }
}
