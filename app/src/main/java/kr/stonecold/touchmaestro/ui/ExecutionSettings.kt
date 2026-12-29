package kr.stonecold.touchmaestro.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import kr.stonecold.touchmaestro.model.ExecutionMode
import kr.stonecold.touchmaestro.model.TapConfig

@Composable
fun ExecutionSettings(config: TapConfig, onChange: (TapConfig) -> Unit) {
    Text("실행 모드", style = MaterialTheme.typography.titleMedium)
    val choices = listOf(ExecutionMode.INFINITE to "무한 반복", ExecutionMode.REPEAT to "횟수 반복", ExecutionMode.DURATION to "시간 제한 (초)", ExecutionMode.ONCE to "1회 수행")
    choices.forEach { (mode, label) ->
        Row(Modifier.fillMaxWidth().selectable(selected = config.executionMode == mode, onClick = { onChange(config.copy(executionMode = mode)) }, role = Role.RadioButton), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = config.executionMode == mode, onClick = null)
            Text(label)
        }
    }
    if (config.executionMode == ExecutionMode.REPEAT || config.executionMode == ExecutionMode.DURATION) {
        val repeat = config.executionMode == ExecutionMode.REPEAT
        val value = if (repeat) config.repeatCount else config.durationSeconds
        var text by remember(repeat, value) { mutableStateOf(value.toString()) }
        OutlinedTextField(value = text, onValueChange = { input ->
            val number = input.filter(Char::isDigit).toIntOrNull()
            if (number != null && number > 0) {
                text = number.toString()
                onChange(if (repeat) config.copy(repeatCount = number) else config.copy(durationSeconds = number))
            }
        }, label = { Text(if (repeat) "반복 횟수" else "실행 시간 (초)") },
            supportingText = { Text(if (repeat) "전체 좌표 또는 작업을 한 바퀴 실행하면 1회입니다." else "일시정지 시간은 제외됩니다.") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
    }
    HorizontalDivider()
}
