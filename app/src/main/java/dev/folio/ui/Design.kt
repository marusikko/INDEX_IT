package dev.folio.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import dev.folio.data.*

import androidx.compose.ui.semantics.*

enum class Appearance { Day, System, Dark }
internal var night by mutableStateOf(false)
    private set
val Ink get() = if (overcast && night) Color(0xffe5edf9) else if (overcast) Color(0xff182437) else if (night) Color(0xfff3f2ef) else Color(0xff29292b)
val Muted get() = if (overcast && night) Color(0xffaabbd2) else if (overcast) Color(0xff52647b) else if (night) Color(0xffb4b4ba) else Color(0xff646468)
val Paper get() = if (glass2) (if(night) Color(0xff101012) else Color(0xfff2f2f7)) else if (overcast && night) Color(0xff202d42) else if (overcast) Color(0xffe4ebf5) else if (night) Color(0xff262628) else Color(0xffefeff0)
val Sheet get() = if (glass2) (if(night) Color(0xff1c1c1e) else Color.White) else if (overcast && night) Color(0xff152238) else if (overcast) Color(0xfff3f7ff) else if (night) Color(0xff131314) else Color.White
val Signal get() = if (glass2) (if(night) Color(0xff409cff) else Color(0xff0069df)) else if (overcast && night) Color(0xffa9ceff) else if (overcast) Color(0xff3169b1) else if (night) Color(0xffff493e) else Color(0xffdc3026)
val Tile = RoundedCornerShape(12.dp)
val Mono = androidx.compose.ui.text.TextStyle(
    fontFamily = FontFamily(Font(dev.folio.R.font.space_mono)), fontSize = 12.sp, letterSpacing = 0.5.sp
)

@Composable
fun FolioTheme(dark: Boolean, content: @Composable () -> Unit) {
    SideEffect { night = dark }
    val family = if(glass2) FontFamily.SansSerif else FontFamily(Font(dev.folio.R.font.space_grotesk))
    val typography = with(Typography()) {
        copy(
            displayLarge = displayLarge.copy(fontFamily = family),
            displayMedium = displayMedium.copy(fontFamily = family),
            displaySmall = displaySmall.copy(fontFamily = family),
            headlineLarge = headlineLarge.copy(fontFamily = family),
            headlineMedium = headlineMedium.copy(fontFamily = family),
            headlineSmall = headlineSmall.copy(fontFamily = family),
            titleLarge = titleLarge.copy(fontFamily = family),
            titleMedium = titleMedium.copy(fontFamily = family),
            titleSmall = titleSmall.copy(fontFamily = family),
            bodyLarge = bodyLarge.copy(fontFamily = family),
            bodyMedium = bodyMedium.copy(fontFamily = family),
            bodySmall = bodySmall.copy(fontFamily = family),
            labelLarge = labelLarge.copy(fontFamily = family),
            labelMedium = labelMedium.copy(fontFamily = family),
            labelSmall = labelSmall.copy(fontFamily = family),
        )
    }
    MaterialTheme(typography = typography, colorScheme = if (dark) darkColorScheme(primary = Signal, onPrimary = Color.White,
        background = Sheet, surface = Sheet, onBackground = Ink, onSurface = Ink) else lightColorScheme(
        primary = Signal, background = Color.White, surface = Color.White,
        onBackground = Ink, onSurface = Ink
    )) { CompositionLocalProvider(LocalContentColor provides Ink, content = content) }
}

enum class Symbol { SEARCH, SORT, BRUSH, DISC, LIST, GRID, EDIT, CLOSE }

@Composable
fun Tool(symbol: Symbol, label: String, selected: Boolean = false, action: () -> Unit) {
    IconButton(onClick = action, modifier = Modifier.size(48.dp)
        .semantics { contentDescription = label }) {
        Canvas(Modifier.size(22.dp)) {
            val d = size.width / 22
            val color = if (selected) Signal else Ink
            fun line(a: Int, b: Int, c: Int, e: Int) =
                drawLine(color, Offset(a*d,b*d), Offset(c*d,e*d), 2*d, StrokeCap.Square)
            when (symbol) {
                Symbol.LIST -> repeat(3) { i ->
                    val y = 4 + i*7
                    drawCircle(if (i == 0) Signal else color, 1.7f*d, Offset(2*d,y*d))
                    line(7,y,20,y)
                }
                Symbol.GRID -> repeat(4) { i ->
                    drawRect(if (i == 0) Signal else color, Offset((1+i%2*11)*d,(1+i/2*11)*d),Size(9*d,9*d))
                }
                Symbol.DISC -> {
                    drawCircle(color, 9*d, style = Stroke(2*d))
                    drawCircle(color, 2*d)
                    drawArc(Signal,-70f,90f,false,Offset(5*d,5*d),Size(12*d,12*d),style=Stroke(2*d))
                }
                Symbol.BRUSH -> {
                    drawLine(color, Offset(10*d,12*d),Offset(20*d,2*d),3.6f*d,StrokeCap.Round)
                    drawPath(Path().apply {
                        moveTo(d,20*d); cubicTo(6*d,18*d,2*d,12*d,8*d,13*d)
                        cubicTo(14*d,16*d,8*d,23*d,d,20*d); close()
                    },Signal)
                }
                Symbol.SEARCH -> {
                    drawRoundRect(color, Offset(2*d,2*d), Size(13*d,13*d), CornerRadius(4*d), Stroke(2*d))
                    line(15,15,20,20)
                }
                Symbol.SORT -> {
                    line(2,5,20,5)
                    line(2,11,14,11)
                    line(2,17,8,17)
                }
                Symbol.CLOSE -> {
                    line(4,4,18,18)
                    line(4,18,18,4)
                }
                Symbol.EDIT -> {
                    val nib = Path().apply {
                        moveTo(2*d,20*d); lineTo(3*d,14*d); lineTo(14*d,3*d)
                        lineTo(19*d,8*d); lineTo(8*d,19*d); close()
                    }
                    drawPath(nib, Ink)
                    drawLine(Signal, Offset(16*d,1.5f*d), Offset(20.5f*d,6*d), 3*d)
                }
            }
        }
    }
}
