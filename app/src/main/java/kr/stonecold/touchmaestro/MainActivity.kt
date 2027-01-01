package kr.stonecold.touchmaestro

import android.Manifest
import android.content.Intent
import android.content.ComponentName
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityManager
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kr.stonecold.touchmaestro.data.TapConfigRepository
import kr.stonecold.touchmaestro.data.ProfileBackup
import kr.stonecold.touchmaestro.model.TapperStatus
import kr.stonecold.touchmaestro.service.TapperService
import kr.stonecold.touchmaestro.service.TextInputService
import kr.stonecold.touchmaestro.ui.MainScreen
import kr.stonecold.touchmaestro.ui.SettingsScreen
import kr.stonecold.touchmaestro.ui.WorkflowScreen
import kr.stonecold.touchmaestro.model.ProfileMode
import kr.stonecold.touchmaestro.model.ActionType
import kr.stonecold.touchmaestro.ui.TestScreen
import kr.stonecold.touchmaestro.ui.ImageTouchScreen
import kr.stonecold.touchmaestro.ui.ImageColorScreen
import kr.stonecold.touchmaestro.model.TapConfig
import kr.stonecold.template.ui.theme.AndroidTemplateTheme

class MainActivity : ComponentActivity() {
    private lateinit var repository: TapConfigRepository
    private val hasOverlayPermissionState = mutableStateOf(false)
    private val hasAccessibilityPermissionState = mutableStateOf(false)
    private val hasNotificationPermissionState = mutableStateOf(false)
    private val showSettingsState = mutableStateOf(false)
    private val imageUri = mutableStateOf<Uri?>(null)
    private val showCoordinatePicker = mutableStateOf(false)
    private val imageConfig = mutableStateOf<TapConfig?>(null)
    private val colorImageSelection = mutableStateOf<Pair<Int, Int>?>(null)
    private val workflowImageIndex = mutableStateOf<Int?>(null)
    private val pickForTest = mutableStateOf(false)
    private val testImageUri = mutableStateOf<Uri?>(null)
    private val showTestState = mutableStateOf(false)
    private val imagePicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (pickForTest.value) {
            pickForTest.value = false
            if (uri != null) {
                testImageUri.value = uri
                showTestState.value = true
            }
        } else {
            imageUri.value = uri
            if (uri == null) colorImageSelection.value = null
        }
    }

    private val backupLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) exportProfiles(uri)
    }
    private val restoreLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importProfiles(uri)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ -> refreshPermissions() }

    private val overlaySettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        hasOverlayPermissionState.value = Settings.canDrawOverlays(this)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        repository = TapConfigRepository(this)
        if (savedInstanceState != null) {
            val actionIndex = savedInstanceState.getInt("workflowImageIndex", -1)
            workflowImageIndex.value = actionIndex.takeIf { it >= 0 }
            val colorAction = savedInstanceState.getInt("colorImageAction", -1)
            val colorCondition = savedInstanceState.getInt("colorImageCondition", -1)
            colorImageSelection.value = if (colorAction >= 0 && colorCondition >= 0) colorAction to colorCondition else null
            pickForTest.value = savedInstanceState.getBoolean("pickForTest")
            showCoordinatePicker.value = savedInstanceState.getBoolean("showCoordinatePicker")
            imageUri.value = savedInstanceState.getString("imageUri")?.toUri()
            val current = repository.state.value.selected.config
            val action = current.actions.getOrNull(actionIndex)
            imageConfig.value = if (action != null) current.copy(count = if (action.type == ActionType.SWIPE) 2 else 1, points = listOf(action.start, action.end)) else current
        }
        showSettingsState.value = savedInstanceState?.getBoolean("showSettings")
            ?: (intent?.action == TapperService.ACTION_RETURN_FROM_PICKER)
        refreshPermissions()
        requestNotificationPermissionIfNeeded()

        setContent {
            AndroidTemplateTheme {
                AppUpdateEffect()
                val profileState by repository.state.collectAsStateWithLifecycle()
                val config = profileState.selected.config
                val status by TapperService.status.collectAsStateWithLifecycle()
                val profileChange by TapperService.profileChange.collectAsStateWithLifecycle()
                LaunchedEffect(profileChange) { repository.reload() }
                val errorMessage by TapperService.errorMessage.collectAsStateWithLifecycle()
                val hasOverlayPermission by hasOverlayPermissionState
                val hasAccessibilityPermission by hasAccessibilityPermissionState
                val hasNotificationPermission by hasNotificationPermissionState
                var showSettings by showSettingsState
                var showTest by showTestState
                var testImg by testImageUri
                var sawActiveInTest by remember { mutableStateOf(false) }
                var menuExpanded by remember { mutableStateOf(false) }
                var showUpdateDialog by remember { mutableStateOf(false) }

                val workflowScrollState = rememberScrollState()
                val settingsScrollState = rememberScrollState()
                val mainScrollState = rememberScrollState()
                val selectedImage by imageUri
                val isCoordinatePickerVisible by showCoordinatePicker
                LaunchedEffect(showTest) {
                    if (showTest) {
                        sawActiveInTest = status != TapperStatus.IDLE
                        if (status == TapperStatus.IDLE && Settings.canDrawOverlays(this@MainActivity)) {
                            TapperService.start(this@MainActivity)
                        }
                    } else {
                        sawActiveInTest = false
                    }
                }
                LaunchedEffect(showTest, status) {
                    if (showTest) {
                        if (status != TapperStatus.IDLE) {
                            sawActiveInTest = true
                        } else if (sawActiveInTest) {
                            showTest = false
                            testImg = null
                        }
                    }
                }
                BackHandler(enabled = selectedImage == null && !isCoordinatePickerVisible && (showSettings || showTest)) {
                    if (showSettings) {
                        showSettings = false
                    } else {
                        showTest = false
                        testImg = null
                    }
                }
                AppUpdateMenuDialog(
                    visible = showUpdateDialog,
                    onDismiss = { showUpdateDialog = false },
                )
                if (selectedImage != null && colorImageSelection.value != null) {
                    val colorSelection = colorImageSelection.value!!
                    ImageColorScreen(uri = selectedImage!!, onSave = { point, color ->
                        val current = repository.state.value.selected.config
                        val actions = current.actions.toMutableList()
                        val action = actions.getOrNull(colorSelection.first)
                        val conditions = action?.conditions?.toMutableList()
                        if (action != null && conditions != null && colorSelection.second in conditions.indices) {
                            conditions[colorSelection.second] = conditions[colorSelection.second].copy(point = point, color = color)
                            actions[colorSelection.first] = action.copy(conditions = conditions)
                            repository.updateConfig(current.copy(actions = actions))
                        }
                        colorImageSelection.value = null
                        imageUri.value = null
                    }, onBack = { colorImageSelection.value = null; imageUri.value = null })
                } else if (isCoordinatePickerVisible || (selectedImage != null && colorImageSelection.value == null)) {
                    ImageTouchScreen(
                        uri = selectedImage,
                        config = imageConfig.value,
                        onSave = { updated ->
                            val actionIndex = workflowImageIndex.value
                            if (actionIndex != null) {
                                val current = repository.state.value.selected.config
                                val actions = current.actions.toMutableList()
                                actions.getOrNull(actionIndex)?.let { action ->
                                    actions[actionIndex] = action.copy(start = updated.points[0], end = if (action.type == ActionType.SWIPE) updated.points[1] else action.end)
                                    repository.updateConfig(current.copy(actions = actions))
                                }
                            } else repository.updateConfig(updated)
                            showCoordinatePicker.value = false
                            workflowImageIndex.value = null
                            imageUri.value = null
                        },
                        onBack = {
                            showCoordinatePicker.value = false
                            workflowImageIndex.value = null
                            imageUri.value = null
                        },
                    )
                } else if (showTest) {
                    TestScreen(imageUri = testImg)
                } else Scaffold(
                    topBar = {
                        TopAppBar(
                            title = {
                                Text(if (showSettings) "좌표 및 간격 설정" else "Touch Maestro")
                            },
                            actions = {
                                if (!showSettings) {
                                    Box {
                                        TextButton(onClick = { menuExpanded = true }) {
                                            Text("⋮", style = MaterialTheme.typography.titleLarge)
                                        }
                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false },
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("프로필 백업") }, enabled = status == TapperStatus.IDLE,
                                                onClick = { menuExpanded = false; backupLauncher.launch("TouchMaestro-backup.json") },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("프로필 복구 (기존 프로필 유지)") }, enabled = status == TapperStatus.IDLE,
                                                onClick = { menuExpanded = false; restoreLauncher.launch(arrayOf("*/*")) },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("앱 업데이트") },
                                                onClick = {
                                                    menuExpanded = false
                                                    showUpdateDialog = true
                                                },
                                            )
                                        }
                                    }
                                }
                            },
                        )
                    },
                ) { innerPadding ->
                    if (showSettings) {
                        if (config.mode == ProfileMode.ADVANCED) WorkflowScreen(config = config, hasAccessibilityPermission = hasAccessibilityPermission, onSave = { repository.updateConfig(it); showSettings = false }, onBack = { showSettings = false }, onPick = { draft, index, image ->
                            repository.updateConfig(draft)
                            if (image) {
                                val action = draft.actions[index]
                                workflowImageIndex.value = index
                                imageConfig.value = draft.copy(count = if (action.type == ActionType.SWIPE) 2 else 1, points = listOf(action.start, action.end))
                                pickForTest.value = false
                                imagePicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            } else {
                                val action = draft.actions[index]
                                workflowImageIndex.value = index
                                imageConfig.value = draft.copy(count = if (action.type == ActionType.SWIPE) 2 else 1, points = listOf(action.start, action.end))
                                imageUri.value = null
                                showCoordinatePicker.value = true
                            }
                        }, onPickColor = { draft, index, conditionIndex, image ->
                            repository.updateConfig(draft)
                            if (image) {
                                colorImageSelection.value = index to conditionIndex
                                workflowImageIndex.value = null
                                pickForTest.value = false
                                imagePicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            } else if (Settings.canDrawOverlays(this)) {
                                TapperService.pickColor(this, index, conditionIndex)
                                moveTaskToBack(true)
                            } else overlaySettingsLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:$packageName".toUri()))
                        }, scrollState = workflowScrollState, modifier = Modifier.padding(innerPadding)) else SettingsScreen(
                            config = config,
                            onSave = { updated -> repository.updateConfig(updated) },
                            onBack = { showSettings = false },
                            onPick = { updated ->
                                repository.updateConfig(updated)
                                workflowImageIndex.value = null
                                imageConfig.value = updated
                                imageUri.value = null
                                showCoordinatePicker.value = true
                            },
                            onPickImage = { updated ->
                                repository.updateConfig(updated)
                                pickForTest.value = false
                                workflowImageIndex.value = null
                                imageConfig.value = updated
                                imagePicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            scrollState = settingsScrollState,
                            modifier = Modifier.padding(innerPadding),
                        )
                    } else {
                        MainScreen(
                            config = config,
                            profileState = profileState,
                            onSelectProfile = repository::selectProfile,
                            onSetMode = { repository.updateConfig(config.copy(mode = it)) },
                            onConvertToAdvanced = { repository.updateConfig(config.simpleToAdvanced()) },
                            onMoveProfile = repository::moveSelectedProfile,
                            onAddProfile = repository::addProfile,
                            onRenameProfile = repository::renameSelectedProfile,
                            onDuplicateProfile = repository::duplicateSelectedProfile,
                            onDeleteProfile = repository::deleteSelectedProfile,
                            status = status,
                            errorMessage = errorMessage,
                            hasOverlayPermission = hasOverlayPermission,
                            hasAccessibilityPermission = hasAccessibilityPermission,
                            hasNotificationPermission = hasNotificationPermission,
                            onRequestAccessibilityPermission = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                            onRequestNotificationPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                                }
                            },
                            onRequestOverlayPermission = {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    "package:$packageName".toUri(),
                                )
                                overlaySettingsLauncher.launch(intent)
                            },
                            onStartClick = {
                                TapperService.start(this)
                            },
                            onStopClick = {
                                TapperService.stop(this)
                            },
                            onOpenSettings = { showSettings = true },
                            onOpenTest = {
                                testImg = null
                                showTest = true
                            },
                            onOpenImageTest = {
                                pickForTest.value = true
                                imagePicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            scrollState = mainScrollState,
                            modifier = Modifier.padding(innerPadding),
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
        if (::repository.isInitialized) repository.reload()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == TapperService.ACTION_RETURN_FROM_PICKER) {
            showSettingsState.value = true
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("showSettings", showSettingsState.value)
        outState.putInt("workflowImageIndex", workflowImageIndex.value ?: -1)
        outState.putInt("colorImageAction", colorImageSelection.value?.first ?: -1)
        outState.putInt("colorImageCondition", colorImageSelection.value?.second ?: -1)
        outState.putBoolean("pickForTest", pickForTest.value)
        outState.putBoolean("showCoordinatePicker", showCoordinatePicker.value)
        imageUri.value?.let { outState.putString("imageUri", it.toString()) }
        super.onSaveInstanceState(outState)
    }

    private fun exportProfiles(uri: Uri) {
        if (TapperService.status.value != TapperStatus.IDLE) {
            Toast.makeText(this, "실행을 종료한 뒤 백업하세요.", Toast.LENGTH_LONG).show()
            return
        }
        lifecycleScope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    val backup = repository.exportBackup().toByteArray(StandardCharsets.UTF_8)
                    require(backup.size <= ProfileBackup.MAX_BYTES)
                    val output = contentResolver.openOutputStream(uri, "wt") ?: error("파일을 열 수 없습니다.")
                    output.use { it.write(backup) }
                }.isSuccess
            }
            Toast.makeText(this@MainActivity, if (success) "프로필을 백업했습니다." else "백업 파일을 저장하지 못했습니다.", Toast.LENGTH_LONG).show()
        }
    }

    private fun importProfiles(uri: Uri) {
        lifecycleScope.launch {
            val imported = withContext(Dispatchers.IO) {
                runCatching {
                    val input = contentResolver.openInputStream(uri) ?: error("파일을 열 수 없습니다.")
                    val bytes = input.use {
                        val output = ByteArrayOutputStream()
                        val chunk = ByteArray(8192)
                        while (true) {
                            val read = it.read(chunk)
                            if (read == -1) break
                            require(output.size() + read <= ProfileBackup.MAX_BYTES)
                            output.write(chunk, 0, read)
                        }
                        output.toByteArray()
                    }
                    val json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
                    ProfileBackup.decode(json)
                }
            }
            if (TapperService.status.value != TapperStatus.IDLE) {
                Toast.makeText(this@MainActivity, "실행을 종료한 뒤 복구하세요.", Toast.LENGTH_LONG).show()
            } else {
                val count = imported.getOrNull()?.let { profiles -> runCatching { repository.restoreProfiles(profiles) }.getOrNull() }
                Toast.makeText(this@MainActivity, if (count != null) "프로필 ${count}개를 추가 복구했습니다." else "백업 파일이 올바르지 않거나 읽을 수 없습니다.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun refreshPermissions() {
        hasOverlayPermissionState.value = Settings.canDrawOverlays(this)
        hasNotificationPermissionState.value = getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        val manager = getSystemService(AccessibilityManager::class.java)
        val target = ComponentName(this, TextInputService::class.java)
        hasAccessibilityPermissionState.value = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
            val service = it.resolveInfo.serviceInfo
            ComponentName(service.packageName, service.name) == target
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
