package dev.folio.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog as MaterialAlert
import androidx.compose.material3.DropdownMenu as MaterialMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp

// The grid is recorded once. Each floating control reuses just its own slice of the
// same render tree, including any changing covers, without reading pixels back to the CPU.
internal class ShelfScene(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
}
internal val LocalShelfScene = staticCompositionLocalOf<ShelfScene?> { null }

internal fun Modifier.recordShelf(scene: ShelfScene?): Modifier =
    if (scene == null) this else onGloballyPositioned { scene.origin = it.positionInWindow() }
        .drawWithContent {
            scene.layer.record { this@drawWithContent.drawContent() }
            drawLayer(scene.layer)
        }

@Composable
internal fun Modifier.frost(shape: Shape): Modifier {
    if (glass2) return this
    val scene = LocalShelfScene.current ?: return this
    if (Build.VERSION.SDK_INT < 31) return this
    val sample = rememberGraphicsLayer()
    var position by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { position = it.positionInWindow() }
        .clip(shape).drawWithCache {
            val blur = 9.dp.toPx()
            sample.renderEffect = BlurEffect(blur, blur, TileMode.Clamp)
            onDrawBehind {
                val offset = scene.origin - position
                sample.record {
                    translate(offset.x, offset.y) { drawLayer(scene.layer) }
                }
                drawLayer(sample)
            }
        }
}

// Keep lettering above the light and the frost. The two opposed glints trace the bevel.
internal fun Modifier.glassPane(
    shape: Shape = Tile, tint: Color = Sheet, strength: Float = .68f
): Modifier {
    if (overcast) return background(tint.copy(alpha = if (tint == Signal) .20f else .92f), shape)
    if (!glass) return background(tint, shape)
    if (glass2) return satinPane(shape,tint,strength)
    val white = Color.White
    val dark = night
    val shine = if (dark || tint == Ink || tint == Signal) .19f else .44f
    return clip(shape).background(tint.copy(alpha = strength))
        .drawWithCache {
            val sheen = Brush.linearGradient(
                0f to white.copy(shine), .32f to white.copy(shine * .08f),
                .65f to Color.Transparent, 1f to white.copy(shine * .41f),
                end = Offset(size.width * .34f, size.height))
            onDrawBehind { drawRect(sheen) }
        }.border(1.dp, Brush.linearGradient(
            0f to white.copy(if (dark) .66f else .98f),
            .25f to white.copy(.16f), .52f to Ink.copy(.12f),
            .79f to white.copy(.24f), 1f to white.copy(.82f)
        ), shape)
}

internal fun Modifier.glassSky(): Modifier {
    if (!glass) return this
    val dark = night
    if (overcast) return overcastSky()
    if (glass2) return satinSky()
    return drawWithCache {
        val warm = Brush.radialGradient(listOf(Color(0xffff685e).copy(if (dark) .24f else .18f),Color.Transparent),
            Offset(size.width*.1f, size.height*.04f),size.width*.86f)
        val blue = Brush.radialGradient(listOf(Color(0xff688fff).copy(if (dark) .34f else .24f),Color.Transparent),
            Offset(size.width*.94f, size.height*.4f), size.width*.98f)
        val lilac = Brush.radialGradient(listOf(Color(0xffac79d8).copy(.19f),Color.Transparent),
            Offset(size.width*.3f, size.height),size.width*.82f)
        onDrawBehind { drawRect(warm); drawRect(blue); drawRect(lilac) }
    }
}

internal class GlassWindows { var open by mutableIntStateOf(0) }
internal val LocalGlassWindows = staticCompositionLocalOf<GlassWindows?> { null }

@Composable
internal fun GlassWindow() {
    val windows = LocalGlassWindows.current ?: return
    if (glass) DisposableEffect(windows) {
        windows.open++
        onDispose { windows.open-- }
    }
}

// Popups live in separate Android windows. Frost the screen underneath without
// blurring their text or mirroring RenderNodes between different windows.
@Composable
internal fun Modifier.behindGlassWindows(windows: GlassWindows): Modifier {
    if (Build.VERSION.SDK_INT < 31 || !glass) return this
    val blur by androidx.compose.animation.core.animateFloatAsState(
        if (windows.open > 0) 10f else 0f,
        androidx.compose.animation.core.tween(165), label = "Window frost"
    )
    return graphicsLayer {
        val radius = blur * density
        renderEffect = if (radius > .1f) BlurEffect(radius, radius, TileMode.Clamp) else null
    }
}

internal fun Modifier.systemShade(top: androidx.compose.ui.unit.Dp, bottom: androidx.compose.ui.unit.Dp): Modifier {
    if (!glass) return this
    val paper = Paper
    return drawWithCache {
        val upper = Brush.verticalGradient(listOf(paper.copy(.9f), paper.copy(.68f), Color.Transparent),
            endY = top.toPx() + 27.dp.toPx())
        val lower = Brush.verticalGradient(listOf(Color.Transparent, paper.copy(.83f)),
            startY = size.height - bottom.toPx() - 15.dp.toPx())
        onDrawBehind {
            if (top.value > 0) drawRect(upper)
            if (bottom.value > 0) drawRect(lower)
        }
    }
}

@Composable
internal fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.extraLarge,
    containerColor: Color = androidx.compose.material3.AlertDialogDefaults.containerColor
) {
    GlassWindow()
    val outline = if (glass) RoundedCornerShape(30.dp) else shape
    MaterialAlert(onDismissRequest, confirmButton,
        modifier = if (glass) modifier.glassPane(outline, Sheet, if (Build.VERSION.SDK_INT >= 31) .80f else .94f) else modifier,
        dismissButton = dismissButton, title = title, text = text, shape = outline,
        containerColor = if (glass) Color.Transparent else containerColor)
}

@Composable
internal fun DropdownMenu(
    expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier = Modifier,
    shape: Shape = Tile, containerColor: Color = Sheet, content: @Composable ColumnScope.() -> Unit
) {
    if (expanded) GlassWindow()
    val outline = if (glass && shape == Tile) RoundedCornerShape(24.dp) else shape
    MaterialMenu(expanded, onDismissRequest,
        modifier = modifier,
        shape = outline, containerColor = if (glass) Paper.copy(alpha=.97f) else containerColor,
        content = content)
}

