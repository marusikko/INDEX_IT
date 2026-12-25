package dev.folio.ui

import android.graphics.Paint
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.channels.Channel
import kotlin.math.*

/** One clock for the background and the red counter. No pending frames once both are still. */
internal class LiquidMotion(val field: DotField, val scale: Float) {
    val wake = Channel<Unit>(Channel.CONFLATED)
    var frame by mutableIntStateOf(0)
}

@Composable
internal fun rememberLiquidMotion(
    width: Dp, height: Dp, tilt: State<Offset>?, active: Boolean = true, scale: Float = 1f
): LiquidMotion {
    val motion = remember(width, height, scale) {
        LiquidMotion(DotField(width.value / scale, height.value / scale), scale)
    }
    if (active) {
        if (tilt != null) LaunchedEffect(motion, tilt) {
            snapshotFlow { tilt.value }.collect { motion.wake.trySend(Unit) }
        }
        LaunchedEffect(motion, tilt) {
            for (event in motion.wake) {
                var last = 0L
                do {
                    val time = withFrameNanos { it }
                    val dt = if (last == 0L) .012f else (time - last) * 1e-9f
                    last = time
                    val lean = tilt?.value ?: Offset.Zero
                    val moving = motion.field.advance(dt, lean.x, lean.y)
                    motion.frame++
                } while (moving)
            }
        }
    }
    return motion
}

// Observe before scroll/click handlers. Never consume an event, even when pinching.
internal fun Modifier.liquidInput(motion: LiquidMotion?): Modifier =
    if (motion == null) this else pointerInput(motion) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                for (change in event.changes) {
                    if (!change.pressed) continue
                    val unit = density * motion.scale
                    val end = change.position / unit
                    val start = if (change.previousPressed) change.previousPosition / unit else end
                    if (start == end && change.previousPressed) continue
                    motion.field.disturb(start.x, start.y, end.x, end.y, !change.previousPressed)
                    motion.wake.trySend(Unit)
                }
            }
        }
    }

@Composable
internal fun LiquidBackdrop(motion: LiquidMotion, modifier: Modifier, header: Dp = 0.dp, footer: Dp = 0.dp) {
    val f = motion.field
    val ink = Ink
    val sheet = Sheet
    val dark = night
    Spacer(modifier.graphicsLayer { clip = true }.drawWithCache {
        val radius = 24.dp.toPx()
        val y = header.roundToPx().toFloat()
        val panel = Size(size.width, (size.height - y - footer.roundToPx()).coerceAtLeast(0f))
        // Keep the field quiet behind labels. Denser bands and the wake of a swipe
        // use slightly larger dots, batched by tone instead of drawing one path per dot.
        val levels = Array(7) { level ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                strokeCap = Paint.Cap.ROUND
                strokeWidth = (1.35f + level * .14f) * density
                color = ink.copy(alpha = (if (dark) .12f else .095f) + level * .036f).toArgb()
            }
        }
        val points = Array(levels.size) { FloatArray(f.x.size * 2) }
        val used = IntArray(levels.size)
        val tone = FloatArray(f.x.size) { i ->
            val px = f.x[i]
            val py = f.y[i]
            val wave = cos(.028f * px + .017f * py + 1.6f * sin(.026f * py)) +
                sin(.034f * py - .009f * px + 1.2f * cos(.037f * px))
            val band = (1f + .5f * wave)
            val zone = when {
                py < header.value || py > f.height - footer.value -> .55f
                py < header.value + 90f -> 1f
                else -> .7f
            }
            (.65f + .8f * band * band) * zone
        }
        onDrawBehind {
            motion.frame
            if (header > 0.dp) drawRoundRect(sheet, Offset(0f, y), panel, CornerRadius(radius))
            used.fill(0)
            for (i in f.x.indices) {
                val dx = f.dx[i]
                val dy = f.dy[i]
                val level = (tone[i] + .004f * (dx * dx + dy * dy)).roundToInt().coerceAtMost(levels.lastIndex)
                val at = used[level]
                points[level][at] = (f.x[i] + dx) * density
                points[level][at + 1] = (f.y[i] + dy) * density
                used[level] = at + 2
            }
            drawIntoCanvas { canvas ->
                for (level in levels.indices) if (used[level] > 0) {
                    canvas.nativeCanvas.drawPoints(points[level], 0, used[level], levels[level])
                }
            }
        }
    })
}
