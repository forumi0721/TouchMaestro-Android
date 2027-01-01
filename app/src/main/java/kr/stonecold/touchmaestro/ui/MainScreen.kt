package kr.stonecold.touchmaestro.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import kr.stonecold.touchmaestro.R
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kr.stonecold.touchmaestro.data.ProfileState
import kr.stonecold.touchmaestro.model.ProfileMode
import kr.stonecold.touchmaestro.model.TapConfig
import kr.stonecold.touchmaestro.model.TapperStatus

@Composable
fun MainScreen(
    config: TapConfig,
    profileState: ProfileState,
    onSelectProfile: (String) -> Unit,
    onSetMode: (ProfileMode) -> Unit,
    onConvertToAdvanced: () -> Unit,
    onMoveProfile: (Int) -> Unit,
    onAddProfile: (String) -> Boolean,
    onRenameProfile: (String) -> Boolean,
    onDuplicateProfile: (String) -> Boolean,
    onDeleteProfile: () -> Unit,
    status: TapperStatus,
    errorMessage: String?,
    hasOverlayPermission: Boolean,
    hasAccessibilityPermission: Boolean,
    hasNotificationPermission: Boolean,
    onRequestAccessibilityPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTest: () -> Unit,
    onOpenImageTest: () -> Unit,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    val isRunningOrPaused = status != TapperStatus.IDLE

    var menuExpanded by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showDuplicate by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showConvert by remember { mutableStateOf(false) }
    var profileName by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf(false) }

    if (showAdd) {
        AlertDialog(onDismissRequest = { showAdd = false }, title = { Text("프로필 추가") },
            text = { OutlinedTextField(value = profileName, onValueChange = { profileName = it; nameError = false },
                label = { Text("프로필 이름") }, isError = nameError,
                supportingText = { if (nameError) Text("이름을 입력하거나 중복되지 않는 이름을 선택하세요.") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { if (onAddProfile(profileName)) { showAdd = false } else { nameError = true } }) { Text("추가") } },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("취소") } })
    }
    if (showRename) {
        AlertDialog(onDismissRequest = { showRename = false }, title = { Text("프로필 이름 변경") },
            text = { OutlinedTextField(value = profileName, onValueChange = { profileName = it; nameError = false },
                label = { Text("프로필 이름") }, isError = nameError,
                supportingText = { if (nameError) Text("이름을 입력하거나 중복되지 않는 이름을 선택하세요.") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { if (onRenameProfile(profileName)) { showRename = false } else { nameError = true } }) { Text("변경") } },
            dismissButton = { TextButton(onClick = { showRename = false }) { Text("취소") } })
    }
    if (showDuplicate) {
        AlertDialog(onDismissRequest = { showDuplicate = false }, title = { Text("프로필 복제") },
            text = { OutlinedTextField(value = profileName, onValueChange = { profileName = it; nameError = false },
                label = { Text("새 프로필 이름") }, isError = nameError,
                supportingText = { if (nameError) Text("이름을 입력하거나 중복되지 않는 이름을 선택하세요.") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { if (onDuplicateProfile(profileName)) { showDuplicate = false } else { nameError = true } }) { Text("복제") } },
            dismissButton = { TextButton(onClick = { showDuplicate = false }) { Text("취소") } })
    }
    if (showConvert) {
        AlertDialog(onDismissRequest = { showConvert = false }, title = { Text("단순 설정을 Advanced로 변환") },
            text = { Text("단순 터치의 좌표 순서와 간격으로 Advanced 작업을 새로 만듭니다. 기존 Advanced 작업은 대체되며 단순 설정은 유지됩니다.") },
            confirmButton = { TextButton(onClick = { onConvertToAdvanced(); showConvert = false }) { Text("변환") } },
            dismissButton = { TextButton(onClick = { showConvert = false }) { Text("취소") } })
    }
    if (showDelete) {
        AlertDialog(onDismissRequest = { showDelete = false }, title = { Text("프로필 삭제") },
            text = { Text("${profileState.selected.name} 프로필을 삭제할까요?") },
            confirmButton = { TextButton(onClick = { onDeleteProfile(); showDelete = false }) { Text("삭제") } },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("취소") } })
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(modifier = Modifier.weight(1f)) {
                OutlinedButton(onClick = { menuExpanded = true }, enabled = !isRunningOrPaused, modifier = Modifier.fillMaxWidth()) { Icon(painterResource(R.drawable.ic_person), contentDescription = null); Spacer(Modifier.width(8.dp)); Text(profileState.selected.name, maxLines = 1) }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    profileState.profiles.forEach { profile ->
                        DropdownMenuItem(text = { Text(profile.name) }, onClick = { onSelectProfile(profile.id); menuExpanded = false })
                    }
                }
            }
            OutlinedButton(onClick = { profileName = ""; nameError = false; showAdd = true }, enabled = !isRunningOrPaused) { Icon(painterResource(R.drawable.ic_add), contentDescription = null); Text("추가") }
            OutlinedButton(onClick = { showDelete = true }, enabled = !isRunningOrPaused && profileState.profiles.size > 1) { Icon(painterResource(R.drawable.ic_close), contentDescription = null); Text("삭제") }
        }
        val profileIndex = profileState.profiles.indexOfFirst { it.id == profileState.selectedId }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("프로필 순서", modifier = Modifier.weight(1f).padding(top = 12.dp))
            OutlinedButton(onClick = { profileName = profileState.selected.name; nameError = false; showRename = true }, enabled = !isRunningOrPaused) { Text("이름 변경") }
            OutlinedButton(onClick = { profileName = "${profileState.selected.name} 복사본"; nameError = false; showDuplicate = true }, enabled = !isRunningOrPaused) { Text("복제") }
            OutlinedButton(onClick = { onMoveProfile(-1) }, enabled = !isRunningOrPaused && profileIndex > 0, modifier = Modifier.semantics { contentDescription = "프로필을 위로 이동" }) { Text("↑") }
            OutlinedButton(onClick = { onMoveProfile(1) }, enabled = !isRunningOrPaused && profileIndex in 0 until profileState.profiles.lastIndex, modifier = Modifier.semantics { contentDescription = "프로필을 아래로 이동" }) { Text("↓") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onSetMode(ProfileMode.SIMPLE) }, enabled = !isRunningOrPaused) { Text(if (config.mode == ProfileMode.SIMPLE) "✓ 단순 터치" else "단순 터치") }
            OutlinedButton(onClick = { onSetMode(ProfileMode.ADVANCED) }, enabled = !isRunningOrPaused) { Text(if (config.mode == ProfileMode.ADVANCED) "✓ Advanced" else "Advanced") }
        }
        if (config.mode == ProfileMode.SIMPLE) {
            OutlinedButton(onClick = { showConvert = true }, enabled = !isRunningOrPaused, modifier = Modifier.fillMaxWidth()) { Text("단순 설정을 Advanced로 변환") }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "현재 상태: ${status.label}",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = if (config.mode == ProfileMode.SIMPLE) "${config.count}개 지점 순환 · 간격: ${config.intervalMs}ms" else "Advanced · ${config.actions.size}개 작업 순환",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        if (!hasOverlayPermission || !hasAccessibilityPermission || !hasNotificationPermission) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("권한 설정", style = MaterialTheme.typography.titleMedium)
                    if (!hasNotificationPermission) {
                        Text("알림: 실행 상태를 표시합니다.")
                        OutlinedButton(onClick = onRequestNotificationPermission) { Text("알림 허용") }
                    }
                    if (!hasOverlayPermission) {
                        Text("다른 앱 위에 표시: 플로팅 제어에 필요합니다.")
                        OutlinedButton(onClick = onRequestOverlayPermission) { Text("다른 앱 위에 표시 허용") }
                    }
                    if (!hasAccessibilityPermission) {
                        Text("접근성: Advanced 문장 입력에 필요합니다.")
                        OutlinedButton(onClick = onRequestAccessibilityPermission) { Text("접근성 설정 열기") }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = onStartClick,
                enabled = !isRunningOrPaused && hasOverlayPermission && (config.mode == ProfileMode.SIMPLE || config.actions.isNotEmpty()),
                modifier = Modifier.weight(1f),
            ) {
                Icon(painterResource(R.drawable.ic_playarrow), contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("시작")
            }
            Button(
                onClick = onStopClick,
                enabled = isRunningOrPaused,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier.weight(1f),
            ) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("종료")
            }
        }

        OutlinedButton(
            onClick = onOpenSettings,
            enabled = !isRunningOrPaused,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(painterResource(R.drawable.ic_settings), contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (config.mode == ProfileMode.SIMPLE) "좌표 및 간격 설정" else "워크플로 편집")
        }

        OutlinedButton(onClick = onOpenTest, modifier = Modifier.fillMaxWidth()) {
            Icon(painterResource(R.drawable.ic_check), contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("터치 테스트 화면")
        }

        OutlinedButton(onClick = onOpenImageTest, modifier = Modifier.fillMaxWidth()) {
            Icon(painterResource(R.drawable.ic_check), contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("이미지 배경 테스트")
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "시작하면 일시중지 상태로 대기합니다. 플로팅 버튼을 눌러 재개하세요. 완전 종료는 이 화면의 종료 버튼으로 처리됩니다.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
