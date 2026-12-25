package dev.folio.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

// Soft sky colours and translucent clouds echo the weather dashboard.
internal fun Modifier.overcastSky(): Modifier = drawWithCache {
    val sky = Brush.verticalGradient(
        if (night) listOf(Color(0xff17243b), Color(0xff263b57), Color(0xff172338))
        else listOf(Color(0xffc9dcf6), Color(0xffe4eefb), Color(0xfff3f7ff))
    )
    val cloud = Brush.radialGradient(
        listOf(Color.White.copy(if (night) .09f else .62f), Color.Transparent),
        Offset(size.width * .76f, size.height * .16f), size.width * .85f
    )
    onDrawBehind { drawRect(sky); drawRect(cloud) }
}

// Each numeral rolls vertically in its own clipped slot, like a weather reading.
@Composable
internal fun OvercastTotal(count: Int, modifier: Modifier, scroll: CountScroll? = null) {
    val digits = count.toString().padStart(2, '0')
    BoxWithConstraints(modifier, contentAlignment = androidx.compose.ui.Alignment.Center) {
        val font = minOf(maxHeight.value * .76f, maxWidth.value / (digits.length * .72f)).sp
        Row(Modifier.graphicsLayer {
            val p = scroll?.let { (it.hidden / it.limit).coerceIn(0f, 1f) } ?: 0f
            val stretch = scroll?.let { (it.pull / it.limit).coerceIn(0f, .8f) } ?: 0f
            alpha = 1f - p
            translationY = -p * size.height * .7f
            scaleY = 1f - p * .3f + stretch * .85f
            scaleX = 1f + stretch * .12f
        }) {
            digits.forEachIndexed { index, char ->
                key(index) {
                    AnimatedContent(char, modifier = Modifier.width((font.value * .68f).dp),
                        transitionSpec = {
                            val dir = if (targetState > initialState) 1 else -1
                            (slideInVertically(spring(dampingRatio = .82f, stiffness = 290f)) { dir * it } +
                                fadeIn(tween(210)) + scaleIn(initialScale = .92f)) togetherWith
                                (slideOutVertically(tween(270)) { -dir * it } + fadeOut(tween(170)))
                        }, label = "Weather numeral") { value ->
                        Text(value.toString(), fontSize = font, fontWeight = FontWeight.Medium,
                            color = Signal, maxLines = 1, style = androidx.compose.ui.text.TextStyle(
                                fontFeatureSettings = "tnum"
                            ))
                    }
                }
            }
        }
    }
}
