package kr.stonecold.touchmaestro.data

import kr.stonecold.touchmaestro.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** User-selected files contain profiles only, including any plaintext workflow text. */
object ProfileBackup {
    private const val FORMAT = "touch-maestro-profiles"
    private const val VERSION = 1
    const val MAX_BYTES = 8 * 1024 * 1024

    fun encode(state: ProfileState): String {
        val profiles = JSONArray()
        state.profiles.forEach { profile ->
            val config = profile.config
            val points = JSONArray()
            config.points.forEach { points.put(JSONObject().put("x", it.x).put("y", it.y)) }
            val actions = JSONArray()
            config.actions.forEach { action ->
                val conditions = JSONArray()
                action.conditions.forEach { c -> conditions.put(JSONObject().put("x", c.point.x).put("y", c.point.y).put("color", c.color).put("tolerance", c.tolerance)) }
                actions.put(JSONObject().put("type", action.type.name).put("x", action.start.x).put("y", action.start.y)
                    .put("endX", action.end.x).put("endY", action.end.y).put("duration", action.durationMs)
                    .put("delay", action.delayMs).put("keyCode", action.keyCode).put("text", action.text)
                    .put("conditionMode", action.conditionMode.name).put("conditions", conditions))
            }
            profiles.put(JSONObject().put("id", profile.id).put("name", profile.name).put("count", config.count)
                .put("executionMode", config.executionMode.name).put("repeatCount", config.repeatCount).put("durationSeconds", config.durationSeconds)
                .put("failureAction", config.failureAction.name).put("failureSleepMs", config.failureSleepMs)
                .put("interval", config.intervalMs).put("points", points).put("mode", config.mode.name).put("actions", actions))
        }
        return JSONObject().put("format", FORMAT).put("version", VERSION).put("selectedId", state.selectedId).put("profiles", profiles).toString(2)
    }

    fun decode(json: String): List<TapProfile> {
        val root = JSONObject(json)
        require(root.getString("format") == FORMAT && root.getInt("version") == VERSION) { "지원하지 않는 백업 형식입니다." }
        val array = root.getJSONArray("profiles")
        require(array.length() in 1..10000) { "프로필 개수가 올바르지 않습니다." }
        val ids = mutableSetOf<String>()
        return List(array.length()) { index ->
            val item = array.getJSONObject(index)
            val id = item.getString("id").also { require(it.isNotBlank() && ids.add(it)) }
            val name = item.getString("name").also { require(it.isNotBlank()) }
            val count = item.number("count", 1, TapConfig.MAX_POINTS.toLong()).toInt()
            val interval = item.number("interval", 10, Long.MAX_VALUE)
            val pointArray = item.getJSONArray("points")
            require(pointArray.length() == count)
            val points = List(count) { i -> pointArray.getJSONObject(i).point("x", "y") }
            val mode = ProfileMode.valueOf(item.getString("mode"))
            val actionsArray = item.getJSONArray("actions")
            require(actionsArray.length() <= 10000)
            val actions = List(actionsArray.length()) { i ->
                val a = actionsArray.getJSONObject(i)
                val conditionArray = a.getJSONArray("conditions")
                require(conditionArray.length() <= 10000)
                val conditions = List(conditionArray.length()) { j ->
                    val c = conditionArray.getJSONObject(j)
                    ColorCondition(c.point("x", "y"), c.number("color", 0, 0xffffff).toInt(), c.number("tolerance", 0, 255).toInt())
                }
                WorkflowAction(ActionType.valueOf(a.getString("type")), a.point("x", "y"), a.point("endX", "endY"),
                    a.number("duration", 1, 60000), a.number("delay", 0, Long.MAX_VALUE), a.number("keyCode", 0, 1000).toInt(),
                    a.getString("text"), ConditionMode.valueOf(a.getString("conditionMode")), conditions)
            }
            TapProfile(id, name, TapConfig(count, interval, points, mode, actions,
                if (item.has("executionMode")) ExecutionMode.valueOf(item.getString("executionMode")) else ExecutionMode.INFINITE,
                if (item.has("repeatCount")) item.number("repeatCount", 1, Int.MAX_VALUE.toLong()).toInt() else 2,
                if (item.has("durationSeconds")) item.number("durationSeconds", 1, Int.MAX_VALUE.toLong()).toInt() else 60,
                if (item.has("failureAction")) FailureAction.valueOf(item.getString("failureAction")) else FailureAction.STOP,
                if (item.has("failureSleepMs")) item.number("failureSleepMs", 100, Long.MAX_VALUE) else 1000L))
        }
    }

    private fun JSONObject.number(key: String, min: Long, max: Long): Long {
        val value = get(key)
        require(value is Int || value is Long) { "잘못된 숫자: $key" }
        return (value as Number).toLong().also { require(it in min..max) }
    }
    private fun JSONObject.point(x: String, y: String) = TapPoint(number(x, 0, Int.MAX_VALUE.toLong()).toInt(), number(y, 0, Int.MAX_VALUE.toLong()).toInt())
}

/** Merging never overwrites current profiles; repeated restores create named copies. */
fun mergeRestoredProfiles(current: ProfileState, imported: List<TapProfile>, newId: () -> String = { UUID.randomUUID().toString() }): ProfileState {
    val names = current.profiles.map { it.name.lowercase() }.toMutableSet()
    val ids = current.profiles.map { it.id }.toMutableSet()
    val added = imported.map { profile ->
        var name = profile.name
        var suffix = 1
        while (!names.add(name.lowercase())) {
            name = if (suffix == 1) "${profile.name} (복원)" else "${profile.name} (복원 $suffix)"
            suffix++
        }
        var id = profile.id
        while (!ids.add(id)) id = newId()
        profile.copy(id = id, name = name)
    }
    return current.copy(profiles = current.profiles + added)
}
