@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
package dev.folio.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import dev.folio.data.Entry

val LocalArtwork = compositionLocalOf { false }
val SharedShelf = staticCompositionLocalOf<SharedTransitionScope?> { null }
val ScreenMotion = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

@Composable
fun MovingPoster(entry: Entry, direction: Float = 1f, detail: Boolean = false, delay: () -> Int = { 0 }) {
    val scope = SharedShelf.current
    val page = ScreenMotion.current
    val modifier = if (scope != null && page != null) with(scope) {
        Modifier.sharedElement(rememberSharedContentState("cover/${entry.id}"), page,
            boundsTransform = { _, _ -> tween(410, easing = CubicBezierEasing(.22f,.76f,.18f,1f)) })
    } else Modifier
    val artwork = LocalArtwork.current
    val stagger = remember(artwork) { androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { delay() } }
    val turn = animateFloatAsState(if (artwork) 1f else 0f, tween(420, delayMillis = stagger),label = "Cover flip")
    val reverse by remember(turn) { derivedStateOf { turn.value >= .5f } }
    Box(modifier.graphicsLayer {
        cameraDistance = size.width * 8f + 1f
        if (detail) {
            scaleX = 1f - .095f * kotlin.math.sin(turn.value * Math.PI).toFloat()
            scaleY = scaleX
        }
        rotationY = direction * 180f * (turn.value - if (turn.value >= .5f) 1f else 0f)
    }.then(if (detail) Modifier.shadow(8.dp, Tile, clip = false) else Modifier)) {
        if (reverse && entry.drawingPath != null) {
            Poster(entry.copy(coverPath = entry.drawingPath))
        } else if (reverse) {
            Box(Modifier.fillMaxWidth().aspectRatio(.71f).clip(Tile).background(Color.White)
                .semantics { contentDescription = tr("No drawing") },contentAlignment = Alignment.Center) {
                Canvas(Modifier.widthIn(max = 54.dp).fillMaxWidth(.32f).aspectRatio(1f)) {
                    val d = size.width / 22
                    drawLine(Color(0xff323235),Offset(10*d,12*d),Offset(20*d,2*d),3.6f*d,StrokeCap.Round)
                    drawPath(Path().apply {
                        moveTo(d,20*d); cubicTo(6*d,18*d,2*d,12*d,8*d,13*d)
                        cubicTo(14*d,16*d,8*d,23*d,d,20*d); close()
                    },Signal)
                }
            }
        } else Poster(entry)
    }
}

