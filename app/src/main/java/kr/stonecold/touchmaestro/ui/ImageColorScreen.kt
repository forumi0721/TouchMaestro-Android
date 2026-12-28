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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.core.graphics.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.stonecold.touchmaestro.model.TapPoint
import kotlin.math.min

internal fun imagePixelAt(x: Float, y: Float, width: Int, height: Int, imageWidth: Int, imageHeight: Int): Pair<Int, Int>? {
    if (width <= 0 || height <= 0 || imageWidth <= 0 || imageHeight <= 0) return null
    val scale = min(width.toFloat() / imageWidth, height.toFloat() / imageHeight)
    val left = (width - imageWidth * scale) / 2f
    val top = (height - imageHeight * scale) / 2f
    val px = (x - left) / scale
    val py = (y - top) / scale
    if (px < 0 || py < 0 || px >= imageWidth || py >= imageHeight) return null
    return px.toInt() to py.toInt()
}

@Composable
fun ImageColorScreen(uri: Uri, onSave: (TapPoint, Int) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val bitmap by produceState<android.graphics.Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching { ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, _, _ -> decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE } }.getOrNull()
        }
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var position by remember { mutableStateOf<Offset?>(null) }
    var selectedPoint by remember { mutableStateOf<TapPoint?>(null) }
    var selectedColor by remember { mutableIntStateOf(0) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    var panelPosition by remember { mutableStateOf<Offset?>(null) }
    BackHandler(onBack = onBack)
    Box(Modifier.fillMaxSize().background(Color.Black).onSizeChanged { containerSize = it }) {
        bitmap?.let { image ->
            Image(image.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }.pointerInput(image, origin) {
                detectTapGestures { touch ->
                    val pixel = imagePixelAt(touch.x, touch.y, size.width, size.height, image.width, image.height)
                    if (pixel != null) {
                        position = touch
                        selectedPoint = TapPoint((touch.x + origin.x).toInt(), (touch.y + origin.y).toInt())
                        selectedColor = image[pixel.first, pixel.second] and 0xffffff
                    }
                }
            }) {
                position?.let { drawCircle(Color.Yellow, 14.dp.toPx(), it, alpha = 0.9f) }
            }
        }
        val maxX = (containerSize.width - panelSize.width).coerceAtLeast(0).toFloat()
        val maxY = (containerSize.height - panelSize.height).coerceAtLeast(0).toFloat()
        val panel = panelPosition ?: Offset(maxX / 2, maxY)
        Surface(modifier = Modifier.offset { IntOffset(panel.x.coerceIn(0f, maxX).roundToInt(), panel.y.coerceIn(0f, maxY).roundToInt()) }.fillMaxWidth(0.85f).padding(12.dp).onSizeChanged { panelSize = it }, color = Color(0xE61F2430), shape = androidx.compose.material3.MaterialTheme.shapes.medium) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("↕ 드래그하여 이동", color = Color.White, modifier = Modifier.fillMaxWidth().pointerInput(maxX, maxY) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        val current = panelPosition ?: Offset(maxX / 2, maxY)
                        panelPosition = Offset((current.x + drag.x).coerceIn(0f, maxX), (current.y + drag.y).coerceIn(0f, maxY))
                    }
                })
                Text(if (bitmap == null) "이미지를 불러오는 중이거나 열 수 없습니다." else selectedPoint?.let { "화면 (${it.x}, ${it.y}) · #%06X".format(selectedColor) } ?: "이미지를 눌러 위치와 색상을 선택하세요.", color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("취소") }
                    Button(onClick = { selectedPoint?.let { onSave(it, selectedColor) } }, enabled = selectedPoint != null, modifier = Modifier.weight(1f)) { Text("저장") }
                }
            }
        }
    }
}
