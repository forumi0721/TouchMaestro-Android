package kr.stonecold.touchmaestro.ui

import android.graphics.ImageDecoder
import android.net.Uri
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.stonecold.touchmaestro.service.TapperService

@Composable
fun TestScreen(modifier: Modifier = Modifier, imageUri: Uri? = null) {
    val context = LocalContext.current
    val view = LocalView.current
    DisposableEffect(view) {
        val window = context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.navigationBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.navigationBars())
        }
    }
    val bitmap by produceState<android.graphics.Bitmap?>(null, imageUri) {
        value = if (imageUri == null) null else withContext(Dispatchers.IO) {
            runCatching { ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, imageUri)) }.getOrNull()
        }
    }
    var path by remember { mutableStateOf<List<Offset>>(emptyList()) }
    DisposableEffect(Unit) {
        TapperService.setTestScreenActive(true)
        onDispose { TapperService.setTestScreenActive(false) }
    }
    val lastText by TapperService.lastText.collectAsStateWithLifecycle()
    val lastKey by TapperService.lastKey.collectAsStateWithLifecycle()
    val color = MaterialTheme.colorScheme.primary
    val bgColor = if (imageUri != null) Color.Black else MaterialTheme.colorScheme.background

    Box(modifier.fillMaxSize().background(bgColor).pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val points = mutableListOf(down.position)
            path = points.toList()
            do {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.position != points.last()) {
                    points.add(change.position)
                    path = points.toList()
                }
            } while (change.pressed)
        }
    }) {
        bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
        Canvas(Modifier.fillMaxSize()) {
            path.zipWithNext().forEach { (start, end) -> drawLine(color, start, end, strokeWidth = 5.dp.toPx()) }
            path.firstOrNull()?.let { drawCircle(color, 14.dp.toPx(), it, alpha = 0.8f) }
            if (path.size > 1) path.lastOrNull()?.let { drawCircle(Color.Red, 12.dp.toPx(), it, alpha = 0.9f) }
        }
        Surface(modifier = Modifier.align(Alignment.TopCenter).padding(12.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f), shape = MaterialTheme.shapes.medium) {
            Column(Modifier.padding(12.dp)) {
                Text(if (path.size > 1) "스와이프 감지" else if (path.isNotEmpty()) "터치 감지" else "터치 대기 중")
                Text(lastText?.let { "마지막 문장: $it" } ?: "문장 입력 대기 중")
                Text(lastKey?.let { "마지막 실행 키: ${KeyEvent.keyCodeToString(it)} ($it)" } ?: "키 입력 대기 중")
            }
        }
    }
}
