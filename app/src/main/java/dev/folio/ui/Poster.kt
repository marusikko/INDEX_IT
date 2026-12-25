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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.io.File
import androidx.compose.ui.unit.*
import dev.folio.data.*

internal val posterColors = listOf(
    0xffe62b22, 0xffcf7738, 0xff404c50, 0xfff07a38, 0xff749ca1, 0xff76757a,
    0xffbd653a, 0xff657676, 0xff383d48, 0xffe6443a, 0xff234961, 0xffc33424,
    0xff334189, 0xff49889c
)

@Composable
fun CoverPreview(choice: CoverChoice) = Cover(choice.uri, choice.crop)

@Composable
private fun Cover(source: Any, crop: Crop? = null, drawing: Boolean = false) {
    val context = LocalContext.current
    val request = remember(source, context) {
        ImageRequest.Builder(context).data(source).crossfade(false)
            .allowHardware(true).build()
    }
    var failed by remember(source) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().aspectRatio(.71f).clip(Tile).background(if (drawing) Color.White else Paper),
        contentAlignment = Alignment.Center) {
        AsyncImage(model = request, contentDescription = null,
            modifier = Modifier.matchParentSize().frame(crop),
            contentScale = if (crop == null) ContentScale.Crop else ContentScale.FillBounds,
            onError = { failed = true })
        if (failed) Text(tr("Image unavailable"), Modifier.padding(8.dp), style = Mono, color = Muted)
    }
}

@Composable
fun Poster(entry: Entry) {
    entry.coverPath?.let {
        Cover(File(it), drawing = it == entry.drawingPath)
        return
    }
    val index = Math.floorMod(entry.id - 1, posterColors.size.toLong()).toInt()
    val tone = Color(posterColors.getOrElse(index) { 0xff565960 })
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(.71f).clip(Tile).background(tone)) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val dark = Color(0xff16161c)
            val light = Color(0xffffebc7)
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(.18f), Color.Transparent, dark.copy(.6f))))
            when (index % 4) {
                0 -> {
                    repeat(14) { i ->
                        val y = h * (.28f + i * .035f)
                        val pad = w * i * .035f
                        drawRect(dark, Offset(pad, y), Size(w-2*pad, h*.03f))
                    }
                    drawCircle(light, w*.035f, Offset(w*.5f,h*.8f))
                }
                1 -> {
                    drawCircle(light, w*.29f, Offset(w*.62f,h*.51f))
                    repeat(6) { i ->
                        val y = h*(.53f+i*.061f)
                        val ridge = Path().apply {
                            moveTo(0f,y)
                            quadraticTo(w*.5f,y + (if (i%2==0) w else -w)*.32f,w,y)
                            lineTo(w,h)
                            lineTo(0f,h)
                            close()
                        }
                        drawPath(ridge, dark.copy(.23f+i*.11f))
                    }
                }
                2 -> {
                    repeat(18) { i ->
                        drawCircle(light.copy(.8f),w*(.09f+i*.032f),Offset(w*.5f,h*.65f),
                            style = Stroke(w*.006f))
                    }
                    drawCircle(Signal,w*.063f,Offset(w*.5f,h*.65f))
                }
                else -> {
                    drawCircle(light,w*.23f,Offset(w*.36f,h*.46f))
                    repeat(12) { i ->
                        val x = i*w/11
                        val top = h*(.36f+(i*7%11)*.039f)
                        drawLine(dark,Offset(x,top), Offset(x,h), w*.06f)
                    }
                }
            }
        }
        val size = (maxWidth.value * .115f).coerceIn(8f, 30f)
        Text(entry.title.uppercase(), Modifier.padding(maxWidth * .07f), color = Color.White,
            fontSize = size.sp, lineHeight = (size * 1.05f).sp, fontWeight = FontWeight.Black,
            maxLines = 2, overflow = TextOverflow.Ellipsis, letterSpacing = (-.035).em)
    }
}



