package dev.folio.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*

internal fun Modifier.satinPane(shape: Shape, tint: Color, strength: Float): Modifier {
    val solid = tint == Signal || tint == Ink
    val opacity = if (solid) strength else (.28f + strength * .70f).coerceAtMost(.96f)
    val shine = if (night || solid) .055f else .23f
    return clip(shape).background(tint.copy(alpha=opacity))
        .background(Brush.verticalGradient(listOf(Color.White.copy(shine), Color.Transparent)))
        .border(.75.dp, Brush.verticalGradient(listOf(
            Color.White.copy(if (night) .23f else .9f), Ink.copy(.065f), Ink.copy(.12f)
        )),shape)
}

internal fun Modifier.satinSky() = background(Brush.verticalGradient(
    if (night) listOf(Color(0xff191b20),Color(0xff101114),Color(0xff16181c))
    else listOf(Color(0xffe6ebf1),Color(0xfff8f9fb),Color(0xffeff1f5))
))

@Composable
internal fun SatinTotal(count:Int, height:Dp, scroll:CountScroll) {
    Box(Modifier.fillMaxWidth().height(height),contentAlignment=Alignment.Center) {
        AnimatedContent(count, transitionSpec={
            val sign=if(targetState>initialState) 1 else -1
            (fadeIn(tween(190)) + slideInVertically(spring(.9f,390f)){sign*it/4}) togetherWith
                (fadeOut(tween(135))+slideOutVertically(tween(180)){-sign*it/4})
        },modifier=Modifier.graphicsLayer {
            val t=(scroll.hidden/scroll.limit).coerceIn(0f,1f)
            alpha=1f-t
            scaleX=1f-.16f*t
            scaleY=scaleX
            translationY=-size.height*t*.45f
        }, label="Library total") { value ->
            val digits=value.toString().padStart(2,'0')
            Text(digits, color=Ink, fontFamily=FontFamily.SansSerif, fontWeight=FontWeight.Light,
                fontSize=minOf(height.value*.79f,360f/digits.length).sp, letterSpacing=(-.045).em,
                maxLines=1,style=androidx.compose.ui.text.TextStyle(fontFeatureSettings="tnum"))
        }
    }
}
