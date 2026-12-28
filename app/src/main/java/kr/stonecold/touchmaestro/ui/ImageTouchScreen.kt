package kr.stonecold.touchmaestro.ui

import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.stonecold.touchmaestro.model.TapConfig
import kr.stonecold.touchmaestro.model.TapPoint
import kotlin.math.roundToInt

@Composable
fun ImageTouchScreen(uri: Uri, config: TapConfig?, onSave: (TapConfig) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val bitmap by produceState<android.graphics.Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching { ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) }.getOrNull()
        }
    }
    var edited by remember(config) { mutableStateOf(config) }
    var index by remember { mutableIntStateOf(0) }
    var last by remember { mutableStateOf<Offset?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    var panelPosition by remember { mutableStateOf<Offset?>(null) }
    var changed by remember(config) { mutableStateOf(false) }
    BackHandler {
        val result = edited
        if (changed && result != null) onSave(result) else onBack()
    }

    Box(Modifier.fillMaxSize().background(Color.Black).onSizeChanged { containerSize = it }) {
        bitmap?.let { image ->
            Image(image.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }.pointerInput(edited, origin) {
                detectTapGestures { position ->
                    last = position
                    edited?.let { current ->
                        val points = current.points.toMutableList()
                        points[index] = TapPoint((position.x + origin.x).toInt(), (position.y + origin.y).toInt())
                        edited = current.copy(points = points)
                        changed = true
                        index = (index + 1) % current.count
                    }
                }
            }) {
                val points = edited?.points?.take(edited!!.count)
                if (points != null) {
                    points.forEach { point ->
                        drawCircle(Color.Yellow, 14.dp.toPx(), Offset(point.x - origin.x, point.y - origin.y), alpha = 0.8f)
                    }
                } else {
                    last?.let { drawCircle(Color.Yellow, 14.dp.toPx(), it, alpha = 0.8f) }
                }
            }
        }
        val maxX = (containerSize.width - panelSize.width).coerceAtLeast(0).toFloat()
        val maxY = (containerSize.height - panelSize.height).coerceAtLeast(0).toFloat()
        val position = panelPosition ?: Offset(maxX / 2, maxY)
        Surface(
            modifier = Modifier
                .offset { IntOffset(position.x.coerceIn(0f, maxX).roundToInt(), position.y.coerceIn(0f, maxY).roundToInt()) }
                .fillMaxWidth(0.85f)
                .padding(12.dp)
                .onSizeChanged { panelSize = it },
            color = Color(0xE61F2430),
            shape = MaterialTheme.shapes.medium,
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("↕ 드래그하여 이동", color = Color.White, modifier = Modifier.fillMaxWidth().pointerInput(maxX, maxY) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        val current = panelPosition ?: Offset(maxX / 2, maxY)
                        panelPosition = Offset((current.x + drag.x).coerceIn(0f, maxX), (current.y + drag.y).coerceIn(0f, maxY))
                    }
                })
                Text(
                    text = when {
                        edited == null -> "좌표 설정을 복원하지 못했습니다. 다시 선택해 주세요."
                        bitmap == null -> "이미지를 불러오는 중이거나 열 수 없습니다."
                        else -> "지점 ${index + 1} / ${edited!!.count} 선택 중"
                    },
                    color = Color.White,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("취소") }
                    Button(onClick = { edited?.let(onSave) }, enabled = bitmap != null && edited != null, modifier = Modifier.weight(1f)) { Text("저장") }
                }
            }
        }
    }
}
