package dev.folio.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first

internal class Intro {
    var destination by mutableStateOf(Rect.Zero)
    var font by mutableStateOf(22.sp)
}

internal val LocalIntro = compositionLocalOf<Intro?> { null }

@Composable
internal fun Launch(run: Boolean, content: @Composable () -> Unit) {
    var running by remember { mutableStateOf(run) }
    val intro = remember { Intro() }
    val slide = remember { Animatable(if (run) 0f else 1f) }
    var length by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        if (!running) return@LaunchedEffect
        val motion = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (motion > 0f) {
            repeat(8) {
                length++
                delay((72 * motion).toLong())
            }
            delay((140 * motion).toLong())
            withTimeoutOrNull(800) { snapshotFlow { intro.destination.width }.first { it > 0 } }
            slide.animateTo(1f, tween(540, easing = CubicBezierEasing(.38f,0f,.18f,1f)))
        } else slide.snapTo(1f)
        running = false
    }
    Box(Modifier.fillMaxSize().background(Paper)) {
        CompositionLocalProvider(LocalIntro provides if (running) intro else null) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = slide.value }) { content() }
        }
        if (running) BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
        }, contentAlignment = Alignment.Center) {
            val density = LocalDensity.current
            val large = minOf(42f,maxWidth.value/(6f*density.fontScale))
            Text(buildAnnotatedString {
                append("INDEX_IT".take(length))
                if (length >= 6) addStyle(SpanStyle(color = Signal),5,6)
            }, style = Mono, fontSize = intro.font, letterSpacing = (-1).sp,
                fontWeight = FontWeight.Bold,maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    val t = slide.value
                    scaleX = 1f + (large/intro.font.value - 1f)*(1f-t)
                    scaleY = scaleX
                    if (intro.destination.width > 0) {
                        translationX = (intro.destination.center.x - constraints.maxWidth/2f)*t
                        translationY = (intro.destination.center.y - constraints.maxHeight/2f)*t
                    }
                })
        }
    }
}

@Composable
internal fun Modifier.logoDestination(size: TextUnit): Modifier {
    val intro = LocalIntro.current ?: return this
    return onGloballyPositioned {
        intro.font = size
        intro.destination = it.boundsInRoot()
    }.graphicsLayer { alpha = 0f }
}
