package kr.stonecold.touchmaestro.model

enum class TapperStatus(val label: String) {
    IDLE("대기 중"), RUNNING("실행 중"), PAUSED("일시 중지"),
}

data class TapPoint(val x: Int, val y: Int)

enum class ProfileMode { SIMPLE, ADVANCED }
enum class ExecutionMode { INFINITE, REPEAT, DURATION, ONCE }
enum class FailureAction { STOP, CONTINUE, SLEEP_AND_CONTINUE }
enum class ConditionMode { ALL, ANY }
data class ColorCondition(val point: TapPoint = TapPoint(0, 0), val color: Int = 0, val tolerance: Int = 0)

enum class ActionType { TAP, SWIPE, KEY, TEXT, PAUSE }
data class WorkflowAction(
    val type: ActionType = ActionType.TAP,
    val start: TapPoint = TapPoint(300, 800),
    val end: TapPoint = TapPoint(600, 800),
    val durationMs: Long = 300,
    val delayMs: Long = 100,
    val keyCode: Int = 4,
    val text: String = "",
    val conditionMode: ConditionMode = ConditionMode.ALL,
    val conditions: List<ColorCondition> = emptyList(),
)

data class TapConfig(
    val count: Int = 3,
    val intervalMs: Long = 100L,
    val points: List<TapPoint> = defaultPoints(),
    val mode: ProfileMode = ProfileMode.SIMPLE,
    val actions: List<WorkflowAction> = listOf(WorkflowAction()),
    val executionMode: ExecutionMode = ExecutionMode.INFINITE,
    val repeatCount: Int = 2,
    val durationSeconds: Int = 60,
    val failureAction: FailureAction = FailureAction.STOP,
    val failureSleepMs: Long = 1000L,
) {
    fun simpleToAdvanced(): TapConfig = copy(
        mode = ProfileMode.ADVANCED,
        actions = points.take(count).map { WorkflowAction(type = ActionType.TAP, start = it, delayMs = intervalMs) },
    )

    companion object {
        const val MAX_POINTS = 100
        fun defaultPoints(): List<TapPoint> = listOf(
            TapPoint(300, 800), TapPoint(540, 800), TapPoint(780, 800),
            TapPoint(300, 1200), TapPoint(540, 1200), TapPoint(780, 1200),
        )
        fun defaultPoint(index: Int): TapPoint = defaultPoints().getOrElse(index) { TapPoint(0, 0) }
    }
}
