package kr.stonecold.touchmaestro.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kr.stonecold.touchmaestro.model.*

@Composable
fun WorkflowScreen(config: TapConfig, hasAccessibilityPermission: Boolean, onSave: (TapConfig) -> Unit, onBack: () -> Unit, onPick: (TapConfig, Int, Boolean) -> Unit, onPickColor: (TapConfig, Int, Int, Boolean) -> Unit, scrollState: ScrollState, modifier: Modifier = Modifier) {
    var executionConfig by remember(config) { mutableStateOf(config) }
    val context = LocalContext.current
    val actions = remember(config) { mutableStateListOf(*config.actions.toTypedArray()) }
    Column(modifier.fillMaxSize().verticalScroll(scrollState).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ExecutionSettings(executionConfig) { executionConfig = it }
        Text("워크플로: 위에서 아래 순서로 반복", style = MaterialTheme.typography.titleMedium)
        Text("각 작업 후 대기 시간을 적용합니다. 스와이프 시간은 별도로 설정합니다.")
        actions.forEachIndexed { index, action ->
            key(index) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("작업 ${index + 1}", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { actions[index] = action.copy(type = ActionType.TAP) }) { Text(if (action.type == ActionType.TAP) "✓ 터치" else "터치") }
                            TextButton(onClick = { actions[index] = action.copy(type = ActionType.SWIPE) }) { Text(if (action.type == ActionType.SWIPE) "✓ 스와이프" else "스와이프") }
                            TextButton(onClick = { actions[index] = action.copy(type = ActionType.KEY) }) { Text(if (action.type == ActionType.KEY) "✓ 키" else "키") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { actions[index] = action.copy(type = ActionType.TEXT) }) { Text(if (action.type == ActionType.TEXT) "✓ 문장 입력" else "문장 입력") }
                            TextButton(onClick = { actions[index] = action.copy(type = ActionType.PAUSE) }) { Text(if (action.type == ActionType.PAUSE) "✓ 일시정지" else "일시정지") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { if (index > 0) { actions[index] = actions[index - 1]; actions[index - 1] = action } }, enabled = index > 0) { Text("↑") }
                            TextButton(onClick = { if (index < actions.lastIndex) { actions[index] = actions[index + 1]; actions[index + 1] = action } }, enabled = index < actions.lastIndex) { Text("↓") }
                            TextButton(onClick = { actions.removeAt(index) }) { Text("삭제") }
                        }
                        if (action.type == ActionType.TAP || action.type == ActionType.SWIPE) {
                            OutlinedButton(onClick = { onPick(executionConfig.copy(actions = actions.toList()), index, false) }, modifier = Modifier.fillMaxWidth()) { Text("화면에서 좌표 선택") }
                            OutlinedButton(onClick = { onPick(executionConfig.copy(actions = actions.toList()), index, true) }, modifier = Modifier.fillMaxWidth()) { Text("이미지에서 좌표 선택") }
                            Text(if (action.type == ActionType.SWIPE) "시작점과 끝점을 차례로 누르세요." else "터치할 위치를 누르세요.")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NumberField("시작 X", action.start.x.toLong(), Modifier.weight(1f)) { actions[index] = action.copy(start = action.start.copy(x = it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())) }
                            NumberField("시작 Y", action.start.y.toLong(), Modifier.weight(1f)) { actions[index] = action.copy(start = action.start.copy(y = it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())) }
                        }
                        if (action.type == ActionType.SWIPE) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NumberField("끝 X", action.end.x.toLong(), Modifier.weight(1f)) { actions[index] = action.copy(end = action.end.copy(x = it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())) }
                                NumberField("끝 Y", action.end.y.toLong(), Modifier.weight(1f)) { actions[index] = action.copy(end = action.end.copy(y = it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())) }
                            }
                            NumberField("스와이프 시간 (ms)", action.durationMs, Modifier.fillMaxWidth()) { actions[index] = action.copy(durationMs = it.coerceIn(1, 60000)) }
                        }
                        } else if (action.type == ActionType.TEXT) {
                            OutlinedTextField(value = action.text, onValueChange = { actions[index] = action.copy(text = it) }, label = { Text("입력할 단어 또는 문장") }, modifier = Modifier.fillMaxWidth())
                            Text("선택된 입력란의 커서 위치에 입력합니다.")
                            if (!hasAccessibilityPermission) {
                                Text("문장 입력을 사용하려면 접근성 서비스를 켜세요.")
                                OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) { Text("접근성 설정 열기") }
                            }
                        } else if (action.type == ActionType.PAUSE) {
                            Text("조건이 일치하면 실행을 일시정지합니다. 플로팅 버튼에서 다시 시작할 수 있습니다.")
                        } else {
                            var expanded by remember { mutableStateOf(false) }
                            val keys = listOf("뒤로" to 4, "홈" to 3, "최근 앱" to 187, "엔터" to 66, "스페이스" to 62, "탭" to 61, "위" to 19, "아래" to 20, "왼쪽" to 21, "오른쪽" to 22, "확인" to 23, "볼륨 올리기" to 24, "볼륨 내리기" to 25)
                            Box {
                                OutlinedButton(onClick = { expanded = true }) { Text("키 선택: ${keys.firstOrNull { it.second == action.keyCode }?.first ?: action.keyCode}") }
                                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                    keys.forEach { (label, code) -> DropdownMenuItem(text = { Text(label) }, onClick = { actions[index] = action.copy(keyCode = code); expanded = false }) }
                                }
                            }
                            NumberField("Android 키 코드", action.keyCode.toLong(), Modifier.fillMaxWidth()) { actions[index] = action.copy(keyCode = it.coerceIn(0, 1000).toInt()) }
                        }
                        HorizontalDivider()
                        Text("색상 조건", style = MaterialTheme.typography.titleSmall)
                        Text("조건이 없으면 항상 실행하고, 불일치하면 다음 작업으로 넘어갑니다.")
                        if (action.conditions.isNotEmpty()) {
                            Row {
                                TextButton(onClick = { actions[index] = action.copy(conditionMode = ConditionMode.ALL) }) { Text(if (action.conditionMode == ConditionMode.ALL) "✓ AND (모두)" else "AND (모두)") }
                                TextButton(onClick = { actions[index] = action.copy(conditionMode = ConditionMode.ANY) }) { Text(if (action.conditionMode == ConditionMode.ANY) "✓ OR (하나)" else "OR (하나)") }
                            }
                        }
                        action.conditions.forEachIndexed { conditionIndex, condition ->
                            fun update(c: ColorCondition) { actions[index] = action.copy(conditions = action.conditions.toMutableList().also { it[conditionIndex] = c }) }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("조건 ${conditionIndex + 1}", modifier = Modifier.weight(1f).padding(top = 12.dp))
                                TextButton(onClick = {
                                    if (conditionIndex > 0) {
                                        val list = action.conditions.toMutableList()
                                        list[conditionIndex] = list[conditionIndex - 1]
                                        list[conditionIndex - 1] = condition
                                        actions[index] = action.copy(conditions = list)
                                    }
                                }, enabled = conditionIndex > 0) { Text("↑") }
                                TextButton(onClick = {
                                    if (conditionIndex < action.conditions.lastIndex) {
                                        val list = action.conditions.toMutableList()
                                        list[conditionIndex] = list[conditionIndex + 1]
                                        list[conditionIndex + 1] = condition
                                        actions[index] = action.copy(conditions = list)
                                    }
                                }, enabled = conditionIndex < action.conditions.lastIndex) { Text("↓") }
                                TextButton(onClick = { actions[index] = action.copy(conditions = action.conditions.filterIndexed { i, _ -> i != conditionIndex }) }) { Text("조건 삭제") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NumberField("X", condition.point.x.toLong(), Modifier.weight(1f)) { update(condition.copy(point = condition.point.copy(x = it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))) }
                                NumberField("Y", condition.point.y.toLong(), Modifier.weight(1f)) { update(condition.copy(point = condition.point.copy(y = it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))) }
                            }
                            var hex by remember(condition.color) { mutableStateOf("%06X".format(condition.color and 0xffffff)) }
                            OutlinedTextField(value = hex, onValueChange = { input -> hex = input.filter { it in '0'..'9' || it.uppercaseChar() in 'A'..'F' }.take(6); if (hex.length == 6) update(condition.copy(color = hex.toInt(16))) }, label = { Text("색상 RGB (16진수)") }, isError = hex.length != 6, singleLine = true, modifier = Modifier.fillMaxWidth())
                            NumberField("채널별 허용 오차 (0~255)", condition.tolerance.toLong(), Modifier.fillMaxWidth()) { update(condition.copy(tolerance = it.coerceIn(0, 255).toInt())) }
                            OutlinedButton(onClick = { onPickColor(executionConfig.copy(actions = actions.toList()), index, conditionIndex, false) }, enabled = hasAccessibilityPermission, modifier = Modifier.fillMaxWidth()) { Text("화면에서 위치와 색상 선택") }
                            OutlinedButton(onClick = { onPickColor(executionConfig.copy(actions = actions.toList()), index, conditionIndex, true) }, modifier = Modifier.fillMaxWidth()) { Text("이미지에서 위치와 색상 선택") }
                            TextButton(onClick = { actions[index] = action.copy(conditions = action.conditions.filterIndexed { i, _ -> i != conditionIndex }) }) { Text("조건 삭제") }
                        }
                        if (!hasAccessibilityPermission) Text("색상 확인에는 접근성 서비스가 필요합니다.")
                        OutlinedButton(onClick = { actions[index] = action.copy(conditions = action.conditions + ColorCondition()) }, modifier = Modifier.fillMaxWidth()) { Text("색상 조건 추가") }
                        NumberField("작업 후 대기 (ms)", action.delayMs, Modifier.fillMaxWidth()) { actions[index] = action.copy(delayMs = it.coerceIn(0, 3600000)) }
                    }
                }
            }
        }
        OutlinedButton(onClick = { actions.add(WorkflowAction()) }, modifier = Modifier.fillMaxWidth()) { Text("작업 추가") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("취소") }
            Button(onClick = { onSave(executionConfig.copy(actions = actions.toList())) }, enabled = actions.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("저장") }
        }
    }
}

@Composable
private fun NumberField(label: String, value: Long, modifier: Modifier, onChange: (Long) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(value = text, onValueChange = { input -> text = input.filter(Char::isDigit); text.toLongOrNull()?.let(onChange) }, label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = modifier)
}
