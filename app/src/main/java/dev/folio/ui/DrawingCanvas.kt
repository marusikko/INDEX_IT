package dev.folio.ui

import android.graphics.Bitmap
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import dev.folio.data.Entry
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.floor

private class Viewport {
    var zoom by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    var reset: Job? = null
    fun map(point: Offset, size: IntSize): Offset {
        val center = size.toSize().center
        return center + (point - center - offset) / zoom
    }
    fun transform(event: PointerEvent, size: IntSize) {
        val center = size.toSize().center
        val pivot = event.calculateCentroid(useCurrent = false) - center
        if (!pivot.isSpecified) return
        val next = (zoom * event.calculateZoom()).coerceIn(1f,8f)
        val moved = pivot + (offset - pivot) * (next/zoom) + event.calculatePan()
        val limit = center * (next - 1f)
        offset = Offset(moved.x.coerceIn(-limit.x,limit.x),moved.y.coerceIn(-limit.y,limit.y))
        zoom = next
    }
}

@Composable
internal fun DrawingCanvas(entry: Entry, state: DrawingState, bitmap: Bitmap, busy: Boolean,
    trace: Boolean, pigment: Int, thickness: Float, erase: Boolean, bucket: Boolean) {
    val view = remember { Viewport() }
    val scope = rememberCoroutineScope()
    val layer = remember(bitmap) { bitmap.asImageBitmap() }
    Box(Modifier.aspectRatio(.71f).clip(Tile).background(Color.White)
        .semantics { contentDescription = tr("Cover canvas") }
        .pointerInput(bitmap, thickness, pigment, erase, bucket, busy) {
            if (busy) return@pointerInput
            val canvas = android.graphics.Canvas(bitmap)
            val pen = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = pigment
                strokeWidth = thickness * bitmap.width / 994f
                strokeCap = android.graphics.Paint.Cap.ROUND
                if (erase) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                if (state.working) return@awaitEachGesture
                down.consume()
                view.reset?.cancel()
                state.touching = true
                val ratio = bitmap.width.toFloat()/size.width
                var last = view.map(down.position,size)*ratio
                var multi = false
                var drawing = false
                var finished = false
                fun start() {
                    state.begin()
                    drawing = true
                    canvas.drawPoint(last.x,last.y,pen)
                    state.include(last.x,last.y,pen.strokeWidth/2+2)
                }
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1) {
                            if (drawing) { state.rollback(); drawing = false }
                            multi = true
                            if (event.changes.count { it.pressed && it.previousPressed } >= 2)
                                view.transform(event,size)
                        }
                        val finger = event.changes.firstOrNull { it.id == down.id }
                        if (!multi && finger != null && !bucket) {
                            val point = view.map(finger.position,size)*ratio
                            if (point != last) {
                                if (!drawing) start()
                                canvas.drawLine(last.x,last.y,point.x,point.y,pen)
                                state.include(point.x,point.y,pen.strokeWidth/2+2)
                                state.revision++
                                last = point
                            }
                        }
                        event.changes.forEach { it.consume() }
                        if (event.changes.none { it.pressed }) {
                            if (!multi) {
                                if (bucket) state.fill(floor(last.x).toInt(),floor(last.y).toInt(),pigment)
                                else {
                                    if (!drawing) start()
                                    state.commit()
                                }
                            }
                            finished = true
                            break
                        }
                    }
                } finally {
                    if (!finished && drawing) state.rollback()
                    state.touching = false
                }
            }
        }) {
        Box(Modifier.matchParentSize().graphicsLayer {
            scaleX = view.zoom
            scaleY = view.zoom
            translationX = view.offset.x
            translationY = view.offset.y
        }) {
            if (trace) Box(Modifier.matchParentSize().alpha(.32f)) { Poster(entry) }
            Canvas(Modifier.matchParentSize()) {
                if (state.revision >= 0) drawImage(layer, dstSize = IntSize(size.width.toInt(),size.height.toInt()))
            }
        }
        if (view.zoom > 1f) {
            Button(onClick = {
                view.reset?.cancel()
                val scale = view.zoom
                val start = view.offset
                view.reset = scope.launch {
                    animate(1f,0f,animationSpec = tween(230)) { value,_ ->
                        view.zoom = 1 + (scale-1)*value
                        view.offset = start*value
                    }
                }
            }, modifier = Modifier.align(Alignment.TopCenter).padding(top=8.dp).height(38.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xe5232326), contentColor = Color.White)) {
                Text(tr("Fit to screen"), style = Mono)
            }
        }
    }
}
