package kr.stonecold.touchmaestro.service

import android.accessibilityservice.AccessibilityService
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import androidx.core.graphics.toColorInt
import androidx.core.graphics.get
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.stonecold.touchmaestro.MainActivity
import kr.stonecold.touchmaestro.R
import kr.stonecold.touchmaestro.data.TapConfigRepository
import kr.stonecold.touchmaestro.model.TapPoint
import kr.stonecold.touchmaestro.model.TapConfig
import kr.stonecold.touchmaestro.model.conditionsMatch
import kr.stonecold.touchmaestro.model.ExecutionMode
import kr.stonecold.touchmaestro.model.ProfileMode
import kr.stonecold.touchmaestro.model.ActionType
import kr.stonecold.touchmaestro.model.TapperStatus
import kr.stonecold.touchmaestro.model.FailureAction
import kr.stonecold.touchmaestro.root.RootTapExecutor

class TapperService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val rootExecutor by lazy { RootTapExecutor(applicationInfo.sourceDir, cacheDir) }

    private var windowManager: WindowManager? = null
    private var floatingButton: TextView? = null
    private var profileButton: TextView? = null
    private var profileContainer: View? = null
    private var floatingBubble: TextView? = null
    private var floatingProfileName = ""
    private var profileDialog: AlertDialog? = null
    @Volatile private var runningConfig: TapConfig? = null
    private var floatingControls: View? = null
    private var tapJob: Job? = null
    private val progress = ExecutionProgress { SystemClock.elapsedRealtime() }
    private var pickerView: View? = null
    private var pickerButton: Button? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startTapper()
            ACTION_STOP -> stopTapper()
            ACTION_PICK_COLOR -> startColorPicker(intent.getIntExtra(EXTRA_ACTION_INDEX, -1), intent.getIntExtra(EXTRA_CONDITION_INDEX, -1))
        }
        return START_NOT_STICKY
    }

    private fun startTapper() {
        if (_status.value != TapperStatus.IDLE) return

        _errorMessage.value = null
        _lastKey.value = null
        _lastText.value = null
        startForegroundCompat(buildNotification("일시 중지"))
        _status.value = TapperStatus.PAUSED
        TapperTileService.requestUpdate(this)
        progress.reset()
        runningConfig = TapConfigRepository(this).config.value
        showFloatingButton()

        tapJob?.cancel()
        tapJob = serviceScope.launch(Dispatchers.IO) {
            var index = 0
            var previousConfig: TapConfig? = null
            var consecutiveFailures = 0
            while (isActive && _status.value != TapperStatus.IDLE) {
                try {
                    if (_status.value == TapperStatus.RUNNING) {
                        val config = runningConfig ?: break
                        if (config !== previousConfig) { index = 0; consecutiveFailures = 0; previousConfig = config }
                        if (progress.isComplete(config)) {
                            withContext(Dispatchers.Main) { if (_status.value == TapperStatus.RUNNING && runningConfig === config) stopTapper() }
                            continue
                        }
                        val activePoints = config.points.take(config.count)
                        val actions = config.actions
                        val ok: Boolean
                        val wait: Long
                        if (config.mode == ProfileMode.ADVANCED && actions.isNotEmpty()) {
                            val action = actions[index % actions.size]
                            if (action.conditions.isNotEmpty()) {
                                val outcome = TextInputService.screenshotWithResult()
                                val screenshot = outcome.bitmap ?: rootExecutor.screenshot()
                                val matches = screenshot?.let { bitmap ->
                                    try { conditionsMatch(action.conditions, action.conditionMode) { point ->
                                        if (point.x in 0 until bitmap.width && point.y in 0 until bitmap.height) bitmap[point.x, point.y] else null
                                    } } finally { bitmap.recycle() }
                                }
                                if (_status.value != TapperStatus.RUNNING || config !== runningConfig) continue
                                if (matches == null) {
                                    _errorMessage.value = when {
                                        outcome.serviceDisconnected -> "접근성 서비스가 연결되어 있지 않습니다. 접근성 서비스를 다시 켜세요."
                                        outcome.errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW -> "보안 화면에서는 색상을 확인할 수 없습니다."
                                        outcome.errorCode != null -> "색상 확인에 실패했습니다. (오류 코드: ${outcome.errorCode}) 접근성 서비스와 좌표를 확인하세요."
                                        else -> "색상 확인에 실패했습니다. 접근성 서비스와 좌표를 확인하세요."
                                    }
                                    withContext(Dispatchers.Main) { pauseAfterError() }
                                    continue
                                }
                                if (_status.value != TapperStatus.RUNNING) continue
                                if (!matches) {
                                    index = (index + 1) % actions.size
                                    if (index == 0 && config === runningConfig) progress.completeCycle()
                                    if (!progress.isComplete(config)) delay(if (config.executionMode == ExecutionMode.DURATION) action.delayMs.coerceAtLeast(100).coerceAtMost(progress.remainingMs(config)) else action.delayMs.coerceAtLeast(100))
                                    continue
                                }
                            }
                            if (_status.value != TapperStatus.RUNNING || config !== runningConfig || progress.isComplete(config)) continue
                            if (action.type == ActionType.PAUSE) {
                                index = (index + 1) % actions.size
                                if (index == 0 && config === runningConfig) progress.completeCycle()
                                withContext(Dispatchers.Main) { pauseTapper() }
                                delay(100)
                                continue
                            }
                            ok = when (action.type) {
                                ActionType.TAP -> rootExecutor.tap(action.start.x, action.start.y)
                                ActionType.SWIPE -> rootExecutor.swipe(action.start.x, action.start.y, action.end.x, action.end.y, action.durationMs)
                                ActionType.KEY -> rootExecutor.key(action.keyCode)
                                ActionType.TEXT -> if (testScreenActive) action.text.isNotEmpty() else TextInputService.insert(action.text)
                                ActionType.PAUSE -> true
                            }
                            if (ok && action.type == ActionType.KEY) _lastKey.value = action.keyCode
                            if (ok && action.type == ActionType.TEXT) _lastText.value = action.text
                            wait = action.delayMs
                            if (ok) {
                                index = (index + 1) % actions.size
                                if (index == 0 && config === runningConfig) progress.completeCycle()
                            }
                        } else if (config.mode == ProfileMode.SIMPLE && activePoints.isNotEmpty()) {
                            val point = activePoints[index % activePoints.size]
                            ok = rootExecutor.tap(point.x, point.y)
                            wait = config.intervalMs
                            if (ok) {
                                index = (index + 1) % activePoints.size
                                if (index == 0 && config === runningConfig) progress.completeCycle()
                            }
                        } else { delay(100); continue }
                        if (!isActive) break
                        if (!ok) {
                            consecutiveFailures++
                            when (config.failureAction) {
                                FailureAction.STOP -> {
                                    _errorMessage.value = if (config.mode == ProfileMode.ADVANCED && config.actions.getOrNull(index)?.type == ActionType.TEXT) "문자 입력에 실패했습니다. 접근성 서비스를 켜고 편집 가능한 입력란을 선택하세요." else "명령 실행에 실패했습니다."
                                    withContext(Dispatchers.Main) { pauseAfterError() }
                                }
                                FailureAction.CONTINUE -> Unit
                                FailureAction.SLEEP_AND_CONTINUE -> {
                                    val baseSleepMs = config.failureSleepMs.coerceAtLeast(100L)
                                    val backoffMs = (baseSleepMs * consecutiveFailures.coerceAtMost(5)).coerceAtMost(30_000L)
                                    val actualSleep = if (config.executionMode == ExecutionMode.DURATION) backoffMs.coerceAtMost(progress.remainingMs(config).coerceAtLeast(1)) else backoffMs
                                    delay(actualSleep)
                                }
                            }
                            continue
                        }
                        consecutiveFailures = 0
                        if (_status.value != TapperStatus.RUNNING) continue
                        if (!progress.isComplete(config)) delay(if (config.executionMode == ExecutionMode.DURATION) wait.coerceAtLeast(1).coerceAtMost(progress.remainingMs(config)) else wait.coerceAtLeast(1))
                    } else { consecutiveFailures = 0; delay(100) }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    android.util.Log.e("TouchMaestro", "Execution failed; paused for retry", error)
                    _errorMessage.value = "명령 실행 중 오류가 발생했습니다."
                    withContext(Dispatchers.Main) { pauseAfterError() }
                }
            }
        }
    }

    private fun startColorPicker(actionIndex: Int, conditionIndex: Int) {
        if (_status.value != TapperStatus.IDLE || pickerView != null) return
        startForegroundCompat(buildNotification("색상 선택 중"))
        val repository = TapConfigRepository(this)
        val state = repository.state.value
        val workflowAction = state.selected.config.actions.getOrNull(actionIndex)
        if (workflowAction?.conditions?.getOrNull(conditionIndex) == null) { stopTapper(); return }
        serviceScope.launch {
            delay(700)
            val bitmap = TextInputService.screenshot() ?: withContext(Dispatchers.IO) { rootExecutor.screenshot() }
            if (bitmap == null) {
                _errorMessage.value = "화면 색상을 읽지 못했습니다. 접근성 서비스를 확인하세요."
                stopTapper()
                return@launch
            }
            val overlay = object : View(this@TapperService) {
                private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.YELLOW; textSize = 40f }
                override fun onDraw(canvas: Canvas) {
                    canvas.drawColor(Color.argb(35, 0, 0, 0))
                    canvas.drawText("색상을 확인할 위치를 누르세요", 30f, 100f, paint)
                }
                override fun onTouchEvent(event: MotionEvent): Boolean {
                    if (event.action == MotionEvent.ACTION_UP) {
                        val x = event.rawX.toInt()
                        val y = event.rawY.toInt()
                        if (x in 0 until bitmap.width && y in 0 until bitmap.height) {
                            val current = repository.state.value.selected.config
                            val actions = current.actions.toMutableList()
                            val selected = actions.getOrNull(actionIndex)
                            val conditions = selected?.conditions?.toMutableList()
                            if (selected != null && conditions != null && conditionIndex in conditions.indices) {
                                conditions[conditionIndex] = conditions[conditionIndex].copy(point = TapPoint(x, y), color = bitmap[x, y] and 0xffffff)
                                actions[actionIndex] = selected.copy(conditions = conditions)
                                repository.updateConfig(current.copy(actions = actions), state.selectedId)
                            }
                            performClick()
                            startActivity(Intent(this@TapperService, MainActivity::class.java).apply {
                                action = ACTION_RETURN_FROM_PICKER
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            })
                            bitmap.recycle()
                            stopTapper()
                        }
                    }
                    return true
                }
                override fun performClick(): Boolean { super.performClick(); return true }
            }
            pickerView = overlay
            val params = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }
            windowManager?.addView(overlay, params)
            pickerButton = Button(this@TapperService).apply {
                text = "취소"
                setOnClickListener {
                    bitmap.recycle()
                    startActivity(Intent(this@TapperService, MainActivity::class.java).apply {
                        action = ACTION_RETURN_FROM_PICKER
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    })
                    stopTapper()
                }
            }
            windowManager?.addView(pickerButton, WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.END; y = 120 })
        }
    }

    private fun removePicker() {
        pickerButton?.let { runCatching { windowManager?.removeView(it) }.onFailure { error -> android.util.Log.w("TouchMaestro", "Failed to remove picker view", error) } }
        pickerView?.let { runCatching { windowManager?.removeView(it) }.onFailure { error -> android.util.Log.w("TouchMaestro", "Failed to remove picker view", error) } }
        pickerButton = null
        pickerView = null
    }

    private fun pauseTapper() {
        if (_status.value != TapperStatus.RUNNING) return
        progress.setRunning(false)
        _status.value = TapperStatus.PAUSED
        TapperTileService.requestUpdate(this)
        updateFloatingButtonAppearance()
        updateNotification(TapperStatus.PAUSED.label)
    }

    private fun pauseAfterError() {
        pauseTapper()
        _errorMessage.value?.let { Toast.makeText(this, "$it 일시정지했습니다. 다시 시작해 주세요.", Toast.LENGTH_LONG).show() }
    }

    private fun togglePauseResume() {
        val next = when (_status.value) {
            TapperStatus.RUNNING -> TapperStatus.PAUSED
            TapperStatus.PAUSED -> TapperStatus.RUNNING
            TapperStatus.IDLE -> TapperStatus.IDLE
        }
        progress.setRunning(next == TapperStatus.RUNNING)
        if (next == TapperStatus.RUNNING) _errorMessage.value = null
        _status.value = next
        TapperTileService.requestUpdate(this)
        updateFloatingButtonAppearance()
        updateNotification(next.label)
    }

    private fun stopTapper() {
        _status.value = TapperStatus.IDLE
        tapJob?.cancel()
        tapJob = null
        rootExecutor.close()
        removeFloatingButton()
        removePicker()
        TapperTileService.requestUpdate(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun showFloatingButton() {
        if (floatingControls != null) return
        fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
        fun rounded(color: String, radius: Int = 18) = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat()
            setColor(color.toColorInt())
        }
        fun control(label: String) = TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            minHeight = dp(36)
            minWidth = dp(36)
            isClickable = true
            isFocusable = true
        }
        val positionPrefs = getSharedPreferences("floating_position", Context.MODE_PRIVATE)
        val selectedProfile = TapConfigRepository(this).state.value.selected
        floatingProfileName = selectedProfile.name
        val profile = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val profileArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(8), 0)
            background = rounded("#354A60", 12)
            isClickable = true
            isFocusable = true
            addView(profile)
            setOnClickListener { showProfilePicker() }
        }
        val collapse = control("−").apply {
            textSize = 20f
            contentDescription = "플로팅 창 접기"
        }
        val start = control("").apply { setOnClickListener { togglePauseResume() } }
        val stop = control("■  종료").apply {
            setTextColor("#FFDAD6".toColorInt())
            background = rounded("#64312F", 18)
            contentDescription = "자동 터치 종료"
            setOnClickListener { stopTapper() }
        }
        val bubble = control("◎").apply {
            textSize = 22f
            contentDescription = "플로팅 창 펼치기"
            background = rounded("#285B89", 21)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(profileArea, LinearLayout.LayoutParams(0, dp(34), 1f))
            addView(collapse, LinearLayout.LayoutParams(dp(34), dp(34)))
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(start, LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(3) })
            addView(stop, LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginStart = dp(3) })
        }
        val expanded = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(5), dp(4), dp(5), dp(5))
            addView(header, LinearLayout.LayoutParams(dp(176), dp(36)))
            addView(buttons, LinearLayout.LayoutParams(dp(176), dp(36)).apply { topMargin = dp(4) })
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded("#F01C2635", 18).apply { setStroke(dp(1), "#6B8098".toColorInt()) }
            elevation = dp(8).toFloat()
            addView(expanded)
            addView(bubble, LinearLayout.LayoutParams(dp(42), dp(42)))
        }
        profileButton = profile
        profileContainer = profileArea
        floatingButton = start
        floatingBubble = bubble
        floatingControls = controls

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = positionPrefs.getInt("x", 24)
            y = positionPrefs.getInt("y", 120)
        }
        fun clampPosition() {
            val metrics = windowManager?.currentWindowMetrics ?: return
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val width = (metrics.bounds.width() - insets.left - insets.right).coerceAtLeast(0)
            val height = (metrics.bounds.height() - insets.top - insets.bottom).coerceAtLeast(0)
            val (x, y) = clampFloatingPosition(params.x, params.y, width, height, controls.width, controls.height)
            params.x = x
            params.y = y
        }
        fun setCollapsed(collapsed: Boolean) {
            expanded.visibility = if (collapsed) View.GONE else View.VISIBLE
            bubble.visibility = if (collapsed) View.VISIBLE else View.GONE
            positionPrefs.edit { putBoolean("collapsed", collapsed) }
        }
        collapse.setOnClickListener { setCollapsed(true) }
        bubble.setOnClickListener { setCollapsed(false) }
        setCollapsed(positionPrefs.getBoolean("collapsed", false))
        updateFloatingButtonAppearance()
        controls.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val oldX = params.x
            val oldY = params.y
            clampPosition()
            if (oldX != params.x || oldY != params.y) {
                windowManager?.updateViewLayout(controls, params)
                positionPrefs.edit { putInt("x", params.x); putInt("y", params.y) }
            }
        }
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        fun enableDrag(view: View, triggerOnDownWhenRunning: Boolean = false) {
            var downX = 0f
            var downY = 0f
            var startX = 0
            var startY = 0
            var moved = false
            var handledOnDown = false
            view.setOnTouchListener { touched, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        if (triggerOnDownWhenRunning && _status.value == TapperStatus.RUNNING) {
                            handledOnDown = true
                            touched.performClick()
                            true
                        } else {
                            handledOnDown = false
                            downX = event.rawX; downY = event.rawY
                            startX = params.x; startY = params.y; moved = false
                            true
                        }
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (handledOnDown) return@setOnTouchListener true
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) moved = true
                        if (moved && _status.value == TapperStatus.PAUSED) {
                            params.x = startX + dx.toInt(); params.y = startY + dy.toInt()
                            clampPosition()
                            windowManager?.updateViewLayout(controls, params)
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (handledOnDown) {
                            handledOnDown = false
                            return@setOnTouchListener true
                        }
                        if (!moved) touched.performClick()
                        else if (_status.value == TapperStatus.PAUSED) positionPrefs.edit { putInt("x", params.x); putInt("y", params.y) }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        handledOnDown = false
                        true
                    }
                    else -> false
                }
            }
        }
        enableDrag(profileArea)
        enableDrag(start, triggerOnDownWhenRunning = true)
        enableDrag(stop, triggerOnDownWhenRunning = true)
        enableDrag(collapse)
        enableDrag(bubble)
        windowManager?.addView(controls, params)
    }

    private fun showProfilePicker() {
        if (_status.value != TapperStatus.PAUSED) {
            Toast.makeText(this, "프로필은 일시정지 후 변경할 수 있습니다.", Toast.LENGTH_SHORT).show()
            return
        }
        if (profileDialog?.isShowing == true) return
        val repository = TapConfigRepository(this)
        val state = repository.state.value
        val names = state.profiles.map { it.name }.toTypedArray()
        val selected = state.profiles.indexOfFirst { it.id == state.selectedId }
        val dialog = AlertDialog.Builder(ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault_Dialog_Alert))
            .setTitle("프로필 선택")
            .setSingleChoiceItems(names, selected) { dialog, which ->
                if (_status.value == TapperStatus.PAUSED) {
                    repository.selectProfile(state.profiles[which].id)
                    val profile = repository.state.value.selected
                    progress.reset()
                    runningConfig = profile.config
                    floatingProfileName = profile.name
                    updateFloatingButtonAppearance()
                    _profileChange.value++
                }
                dialog.dismiss()
            }
            .setNegativeButton("취소", null)
            .create()
        dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        dialog.setOnDismissListener { profileDialog = null }
        profileDialog = dialog
        dialog.show()
    }

    private fun updateFloatingButtonAppearance() {
        val button = floatingButton ?: return
        val isPaused = _status.value == TapperStatus.PAUSED
        button.text = if (isPaused) "▶  시작" else "Ⅱ  일시정지"
        button.contentDescription = if (isPaused) "자동 터치 시작" else "자동 터치 일시정지"
        val mode = if (runningConfig?.mode == ProfileMode.ADVANCED) "Advanced" else "단순"
        profileButton?.text = getString(R.string.floating_profile_name, floatingProfileName)
        profileContainer?.contentDescription = "프로필 $floatingProfileName, $mode, ${if (isPaused) "일시정지" else "실행 중"}, 프로필 선택"
        floatingBubble?.text = if (isPaused) "◎" else "◉"
        floatingBubble?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor((if (isPaused) "#285B89" else "#9A5B12").toColorInt())
        }
        floatingBubble?.contentDescription = "플로팅 창 펼치기, ${if (isPaused) "일시정지" else "실행 중"}"
        button.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 18f * resources.displayMetrics.density
            setColor(if (isPaused) "#2563EB".toColorInt() else "#B45309".toColorInt())
        }
    }

    private fun removeFloatingButton() {
        profileDialog?.dismiss()
        profileDialog = null
        profileButton = null
        profileContainer = null
        floatingBubble = null
        runningConfig = null
        floatingControls?.let { view ->
            runCatching { windowManager?.removeView(view) }.onFailure { error -> android.util.Log.w("TouchMaestro", "Failed to remove floating controls", error) }
        }
        floatingControls = null
        floatingButton = null
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Touch Maestro 실행 상태",
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }

    private fun updateNotification(statusText: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(statusText))
    }

    private fun buildNotification(statusText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("상태: $statusText (플로팅 버튼에서 종료 가능)")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        tapJob?.cancel()
        rootExecutor.close()
        removeFloatingButton()
        removePicker()
        _status.value = TapperStatus.IDLE
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_ACTION_INDEX = "action_index"
        private const val EXTRA_CONDITION_INDEX = "condition_index"
        private const val ACTION_PICK_COLOR = "kr.stonecold.touchmaestro.action.PICK_COLOR"
        const val ACTION_START = "kr.stonecold.touchmaestro.action.START"
        const val ACTION_STOP = "kr.stonecold.touchmaestro.action.STOP"
        const val ACTION_RETURN_FROM_PICKER = "kr.stonecold.touchmaestro.action.RETURN_FROM_PICKER"
        private const val CHANNEL_ID = "root_tapper_channel"
        private const val NOTIFICATION_ID = 1001

        private val _profileChange = MutableStateFlow(0L)
        val profileChange: StateFlow<Long> = _profileChange.asStateFlow()
        private val _lastText = MutableStateFlow<String?>(null)
        val lastText: StateFlow<String?> = _lastText.asStateFlow()
        private val _lastKey = MutableStateFlow<Int?>(null)
        val lastKey: StateFlow<Int?> = _lastKey.asStateFlow()

        private val _status = MutableStateFlow(TapperStatus.IDLE)
        val status: StateFlow<TapperStatus> = _status.asStateFlow()

        private val _errorMessage = MutableStateFlow<String?>(null)
        val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

        @Volatile private var testScreenActive = false
        fun setTestScreenActive(active: Boolean) { testScreenActive = active }

        fun start(context: Context) {
            val intent = Intent(context, TapperService::class.java).apply {
                action = ACTION_START
            }
            context.startForegroundService(intent)
        }

        fun pickColor(context: Context, actionIndex: Int, conditionIndex: Int) {
            context.startForegroundService(Intent(context, TapperService::class.java).setAction(ACTION_PICK_COLOR).putExtra(EXTRA_ACTION_INDEX, actionIndex).putExtra(EXTRA_CONDITION_INDEX, conditionIndex))
        }

        fun stop(context: Context) {
            val intent = Intent(context, TapperService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
