package kr.stonecold.touchmaestro.model

import kotlin.math.abs

fun colorMatches(actual: Int, expected: Int, tolerance: Int): Boolean =
    listOf(16, 8, 0).all { shift -> abs(((actual shr shift) and 255) - ((expected shr shift) and 255)) <= tolerance.coerceIn(0, 255) }

fun conditionsMatch(conditions: List<ColorCondition>, mode: ConditionMode, readColor: (TapPoint) -> Int?): Boolean? {
    if (conditions.isEmpty()) return true
    val results = conditions.map { c -> readColor(c.point)?.let { colorMatches(it, c.color, c.tolerance) } ?: return null }
    return if (mode == ConditionMode.ALL) results.all { it } else results.any { it }
}
