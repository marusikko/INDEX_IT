package dev.folio.ui

import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp

internal class RevealOrigin { var center = Offset.Zero }
internal val LocalRevealOrigin = staticCompositionLocalOf<RevealOrigin?> { null }

@Composable
internal fun Modifier.trackPlus(): Modifier {
    val origin = LocalRevealOrigin.current ?: return this
    return onGloballyPositioned {
        origin.center = it.positionInRoot() + Offset(it.size.width*.5f, it.size.height*.5f)
    }
}

/** Retain the original grid, scroll position and live artwork while the editor is open. */
@Composable
internal fun GlassReveal(
    open: Boolean, profile: Boolean, library: @Composable () -> Unit, editor: @Composable () -> Unit
) {
    val origin = remember { RevealOrigin() }
    val progress = remember { Animatable(if (open) 1f else 0f) }
    var center by remember { mutableStateOf(Offset.Zero) }
    var displayed by remember { mutableStateOf(open) }
    var animating by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) {
            center = origin.center
            displayed = true
        }
        if (progress.value != (if (open) 1f else 0f)) {
            animating = true
            progress.animateTo(if (open) 1f else 0f, tween(if (open) 680 else 350,
                easing = CubicBezierEasing(.21f,.48f,.24f,1f)))
            animating = false
            displayed = open
        }
    }
    val wave = if (animating) Modifier.glassWave(center) { progress.value } else Modifier
    Box(Modifier.fillMaxSize().then(wave)) {
        CompositionLocalProvider(LocalRevealOrigin provides origin) {
            Box(Modifier.fillMaxSize().then(if (open) Modifier.clearAndSetSemantics { } else Modifier)
                .graphicsLayer {
                    val p = if (profile) .7f else progress.value
                    if (Build.VERSION.SDK_INT >= 31 && p > 0f) {
                        val blur = (18.dp.toPx() * p).coerceAtLeast(.1f)
                        renderEffect = BlurEffect(blur, blur, TileMode.Clamp)
                    } else renderEffect = null
                    scaleX = 1f + .035f * p
                    scaleY = scaleX
                    if (Build.VERSION.SDK_INT < 31) alpha = 1f - .78f * p
                }) { library() }
        }
        if (displayed) {
            Box(Modifier.fillMaxSize().drawWithCache {
                val circle = Path()
                val reach = waveRadius(size.width, size.height, center)
                onDrawWithContent {
                    val p = progress.value
                    if (p >= 1f) drawContent()
                    else if (p > 0f) {
                        circle.reset()
                        circle.addOval(Rect(center, reach * p))
                        clipPath(circle) { this@onDrawWithContent.drawContent() }
                        if (Build.VERSION.SDK_INT < 33) {
                            drawCircle(Color.White.copy(.56f * (1f-p)), reach*p, center,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                        }
                    }
                }
            }) { editor() }
        }
    }
}
