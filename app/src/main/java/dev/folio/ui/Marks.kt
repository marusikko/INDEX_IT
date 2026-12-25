package dev.folio.ui

import androidx.compose.foundation.layout.safeDrawing

import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import dev.folio.data.CategoryIcon
import dev.folio.data.Stage

@Composable
internal fun StageMark(stage: Stage, side: Dp = 13.dp) {
    val pulse = if (stage == Stage.ACTIVE) {
        rememberInfiniteTransition(label = "In process halo").animateFloat(
            initialValue = .18f, targetValue = .43f,
            animationSpec = infiniteRepeatable(tween(1350, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "Halo intensity"
        )
    } else null
    val density = androidx.compose.ui.platform.LocalDensity.current
    val halo = remember(side, density, Signal, stage) {
        val d = with(density) { side.toPx() }
        if (pulse == null) null else Brush.radialGradient(
            0f to Signal, .38f to Signal, 1f to Signal.copy(alpha = 0f),
            center = Offset(d/2,d/2), radius = d*1.27f)
    }
    Canvas(Modifier.size(side)) {
        val d = size.minDimension
        val border = (d * .1f).coerceAtLeast(1.dp.toPx())
        if (stage == Stage.ACTIVE || stage == Stage.DONE) {
            if (pulse != null && halo != null) drawCircle(halo, d*1.27f, alpha = pulse.value)
            drawRect(Signal)
        } else {
            drawRect(Color.White)
            drawRect(Color(0xffa3a3a9), Offset(border/2, border/2), Size(d-border, d-border), style = Stroke(border))
        }
        val w = d * .16f
        fun minus(color: Color) = drawLine(color, Offset(0f, center.y), Offset(d, center.y), w)
        when (stage) {
            Stage.PAUSED -> minus(Color.Black)
            Stage.DROPPED -> {
                drawLine(Color.Black, Offset.Zero, Offset(d, d), w)
                drawLine(Color.Black, Offset(0f, d), Offset(d, 0f), w)
            }
            else -> Unit
        }
    }
}

@Composable
internal fun TrashButton(label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(46.dp).semantics { contentDescription = label }) {
        Canvas(Modifier.size(32.dp).then(if (glass) Modifier.glassPane(androidx.compose.foundation.shape.CircleShape, strength = .74f) else Modifier)) {
            val stroke = if (glass) Ink else Color.DarkGray
            if (!glass) drawRoundRect(Color.White, cornerRadius = CornerRadius(9.dp.toPx()))
            scale(size.width / 32f, pivot = Offset.Zero) {
                drawRect(stroke, Offset(10.5f, 13f), Size(11f, 10.5f), style = Stroke(2f))
                drawLine(stroke, Offset(7.5f, 9.5f), Offset(24.5f, 9.5f), 2f)
                drawRect(Signal, Offset(13f, 6f), Size(6f, 2.3f))
            }
        }
    }
}

@Composable
internal fun CategoryMark(icon: CategoryIcon, tint: () -> Float, side: Dp = 24.dp, accent: Boolean = false, progress: () -> Float = { 1f }) {
    Canvas(Modifier.size(side)) {
        val active = tint()
        val phase = progress()
        val wave = sin(PI * phase).toFloat()
        val bounce = if (icon.ordinal >= 3) 1f + wave*.14f else 1f
        val ink = lerp(Ink, if (glass) Signal else Color.White, active)
        val base = lerp(Paper, if (glass) Sheet else TabBlack, active)
        val red = lerp(Ink, if (glass && !accent) Ink else Color(0xffff3630), if (accent) 1f else active)
        scale(size.width / 24f * bounce, pivot = Offset.Zero) {
            fun bar(color: Color, x: Int, y: Int, w: Int, h: Int) {
                drawRect(color, Offset(x.toFloat(), y.toFloat()), Size(w.toFloat(), h.toFloat()))
            }
            fun disc(y: Float) {
                val c = Offset(12f, y)
                drawCircle(ink, 9.5f, c)
                drawArc(red, -74f, 135f, false, c - Offset(8f,8f), Size(16f,16f), style = Stroke(3.1f))
                drawCircle(base, 3.2f, c)
                drawCircle(ink, 1.1f, c)
            }
            when (icon) {
                CategoryIcon.GAMEPAD -> {
                    rotate((sin(phase*PI*4)*wave*15).toFloat(), Offset(12f,12f)) {
                    val shell = Path().apply {
                        moveTo(4f, 5f); lineTo(20f, 5f); lineTo(23f, 9f)
                        lineTo(23f, 19f); lineTo(18f, 19f); lineTo(15f, 16f)
                        lineTo(9f, 16f); lineTo(6f, 19f); lineTo(1f, 19f)
                        lineTo(1f, 9f); close()
                    }
                    drawPath(shell, ink)
                    bar(base, 4, 10, 6, 2)
                    bar(base, 6, 8, 2, 6)
                    drawCircle(lerp(base,Signal,wave), 1.6f - wave*.55f, Offset(15f,12.5f))
                    drawCircle(lerp(base, red, active), 2.1f - wave*.6f, Offset(19f,9.5f))
                    }
                }
                CategoryIcon.FILM -> {
                    bar(ink, 2, 9, 20, 12)
                    bar(base, 5, 12, 14, 6)
                    drawPath(Path().apply {
                        moveTo(10f,12f); lineTo(15f,15f); lineTo(10f,18f); close()
                    }, ink)
                    rotate(12f * (1 - abs(phase * 2 - 1)).pow(2), Offset(2f,7f)) {
                    drawLine(ink, Offset(2f, 7f), Offset(21f, 3f), 4f)
                    drawLine(red, Offset(12f, 5f), Offset(21f, 3f), 4f)
                    repeat(3) { i ->
                        val x = 6f + 5*i
                        drawLine(base, Offset(x, 3.6f-i), Offset(x+2, 8f-i), 1.6f)
                    }
                }
                }
                CategoryIcon.BOOK -> {
                    val open = wave * wave
                    val spine = 4f + 8f * open
                    val width = 16f - 6f * open
                    val flap = width * kotlin.math.cos(PI * open).toFloat()
                    // Front board swings around the spine. The page block stays within the binding.
                    drawRoundRect(ink, Offset(spine,2f), Size(width,20f), CornerRadius(1f))
                    drawRect(base,Offset(spine+.5f,3.5f),Size(width-2f,17f))
                    if (flap > 0f) {
                        drawRoundRect(ink,Offset(spine,2f),Size(flap,20f),CornerRadius(1f))
                        drawRect(red,Offset(spine+flap*.15f,2f),Size(flap*.85f,16f))
                        // Recessed page edges, spine seam and a notched ribbon read in monochrome.
                        drawRoundRect(base, Offset(spine+flap*.1f,18f), Size(flap*.9f,2.4f), CornerRadius(1f))
                        drawRect(base, Offset(spine+flap*.16f,3f), Size(flap*.075f,14f))
                        drawPath(Path().apply {
                            moveTo(spine+flap*.61f,2f)
                            lineTo(spine+flap*.61f,10f)
                            lineTo(spine+flap*.73f,8f)
                            lineTo(spine+flap*.85f,10f)
                            lineTo(spine+flap*.85f,2f)
                            close()
                        },base)
                    } else {
                        drawRect(red,Offset(spine+flap,2f),Size(-flap,20f))
                        drawRect(base,Offset(spine+flap*.85f,3.5f),Size(-flap*.8f,17f))
                    }
                    drawLine(ink,Offset(spine+.5f,2f),Offset(spine+.5f,22f),1f)
                }
                CategoryIcon.PRISM -> rotate(45f, Offset(12f,12f)) {
                    bar(ink,4,4,16,16); bar(base,8,8,8,8); bar(red,12,4,8,8)
                }
                CategoryIcon.STEPS -> {
                    bar(ink,2,15,6,7); bar(ink,9,9,6,13); bar(red,16,2,6,20)
                }
                CategoryIcon.CROSS -> {
                    bar(ink,2,9,20,6); bar(ink,9,2,6,20); bar(red,9,9,6,6)
                }
                CategoryIcon.DISC -> disc(12f)
                CategoryIcon.STACK -> {
                    drawOval(ink, Offset(2f, 13f), Size(20f, 9f))
                    drawOval(base, Offset(2f, 10f), Size(20f, 10f))
                    drawOval(ink, Offset(2f, 9f), Size(20f, 9f))
                    drawOval(base, Offset(2f, 6f), Size(20f, 10f))
                    drawOval(ink, Offset(2f, 2f), Size(20f, 12f))
                    drawArc(red, -75f, 142f, false, Offset(3.5f, 3.5f), Size(17f, 9f), style = Stroke(3f))
                    drawOval(base, Offset(9f, 6f), Size(6f, 4f))
                }
                CategoryIcon.TILES -> {
                    bar(ink, 2, 2, 9, 9); bar(ink, 2, 13, 9, 9); bar(ink, 13, 13, 9, 9)
                    drawCircle(red, 4.5f, Offset(17.5f, 6.5f))
                }
                CategoryIcon.WAVE -> {
                    listOf(6, 12, 20, 10, 16).forEachIndexed { i, h ->
                        bar(if (i == 2) red else ink, 1+i*5, 12-h/2, 3, h)
                    }
                }
                CategoryIcon.ORBIT -> {
                    drawCircle(ink, 8f, Offset(11f,13f), style = Stroke(2.5f))
                    drawCircle(ink, 2.5f, Offset(11f,13f))
                    drawCircle(base, 5.5f, Offset(18f,6f))
                    drawCircle(red, 4f, Offset(18f,6f))
                }
            }
        }
    }
}

internal val TabBlack get() = if (night) Color(0xff080809) else Color(0xff494647)

@Composable
internal fun Ribbon(label: String, active: Boolean, modifier: Modifier = Modifier,
                    header: Boolean = false, toggle: () -> Unit) {
    val tick = rememberTick()
    val scope = rememberCoroutineScope()
    val pull = remember { Animatable(0f) }
    val progress = animateFloatAsState(if (active) 1f else 0f, tween(175), label = "Bookmark")
    val inset = androidx.compose.foundation.layout.WindowInsets.safeDrawing.getBottom(androidx.compose.ui.platform.LocalDensity.current)
    Canvas(modifier.then(if (header) Modifier.fillMaxSize() else Modifier.size(48.dp)).semantics {
        contentDescription = label
        selected = active
    }.clickable(remember { MutableInteractionSource() }, null, role = Role.Button) {
        tick()
        scope.launch {
            pull.animateTo(1f, tween(85))
            pull.animateTo(0f, spring(dampingRatio = .48f, stiffness = 440f))
        }
        toggle()
    }) {
        val d = 1.dp.toPx()
        val x = if (header) center.x else size.width - 18*d
        val half = if (header) 8.5f*d else 8*d
        val y = if (header && glass) center.y + 12*d else if (header) size.height + inset.coerceAtMost((52*d).toInt()) + d else -4*d
        val bottom = if (header) center.y - (10 + 7*progress.value + 8*pull.value)*d else (21 + 7*progress.value + 8*pull.value)*d
        val shape = Path().apply {
            moveTo(x-half,y); lineTo(x+half,y); lineTo(x+half,bottom)
            lineTo(x,bottom + half * (if (header) .62f else -.62f)); lineTo(x-half,bottom); close()
        }
        fun outline(width: Float) = Stroke(width*d, join = StrokeJoin.Round)
        drawPath(shape, if (header) Sheet else Color.White, style = outline(4f))
        drawPath(shape, lerp(if (header) Sheet else Color.White, Signal, progress.value))
        drawPath(shape, lerp(if (header) Ink else Color(0xff29292b), Signal, progress.value), style = outline(1.8f))
    }
}
