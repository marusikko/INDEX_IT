package dev.folio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.*
import dev.folio.data.Stage

internal class Guide {
    var tabs by mutableStateOf(dev.folio.data.Category.defaults + dev.folio.data.Category.custom("Custom",dev.folio.data.CategoryIcon.WAVE))
    var selection by mutableStateOf(Selection())
    var step by mutableIntStateOf(0)
    val bounds = mutableStateMapOf<Int,Rect>()
    var sample by mutableStateOf<dev.folio.data.Entry?>(null)
    var poster by mutableStateOf<String?>(null)
    var drawing by mutableStateOf(false)
    var target by mutableStateOf("MOVIE")
    fun advance(from:Int,to:Int) { if(step==from) step=to }
}
internal val LocalGuide = compositionLocalOf<Guide?> { null }
internal fun Modifier.guide(index:Int):Modifier = composed {
    val tour = LocalGuide.current
    onGloballyPositioned { if (index>=0) tour?.bounds?.set(index,it.boundsInRoot()) }
}

private val tips = listOf(
    "Tap a category to switch shelves. You can also swipe.",
    "Hold a tab, then drag it to change the order.",
    "Hold your custom tab to choose its icon. Tap its name to rename it.",
    "Tap the counter to filter by status, sort or search.",
    "Tap here to switch between covers and a list with ratings.",
    "Tap here to switch between original and drawn covers.",
    "Tap + to create an entry. Enter a title, choose a status and save.",
    "Hold INDEX_IT to preview and share the covers matching your filters."
)

internal const val PRACTICE_ID = -1997L
private val order = listOf(0,1,2,3,4,6,8,9,10,11,12,13,5,7)

@Composable
internal fun Tutorial(guide: Guide, finish:()->Unit) {
    val step = guide.step
    if (step !in order) return
    val bounds = guide.bounds[step]
    val pulse = rememberInfiniteTransition(label="Guide").animateFloat(.55f,1f,
        infiniteRepeatable(tween(750),RepeatMode.Reverse),label="Target")
    BackHandler { finish() }
    val text = when(step) {
        1 -> "Hold the highlighted tab and drag it to a different position."
        2 -> "Hold the custom tab, then choose an icon."
        3 -> "Open filters. Pick a status or tap outside to close."
        8 -> "Titanic is ready. Tap Add to create a practice entry."
        9 -> "Open Titanic in your library."
        10 -> "Tap the brush to draw a cover."
        11 -> "Turn on tracing to see the original cover under your drawing."
        12 -> "Draw a line on the canvas. Hold any tool for a hint."
        13 -> "Save the drawing to return to your shelf."
        else -> tips[step]
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val area = bounds ?: Rect.Zero
        val density = androidx.compose.ui.platform.LocalDensity.current
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val hole = area.inflate(3.dp.value*density.density)
        val light = step==12 || step==13
        Canvas(Modifier.fillMaxSize()) {
            val path = Path().apply { addRoundRect(RoundRect(hole,CornerRadius(12.dp.toPx()))) }
            clipPath(path,ClipOp.Difference) { drawRect(Color.Black.copy(if(light) .12f else .54f)) }
            if (bounds!=null) drawPath(path,Signal,alpha=pulse.value,style=Stroke(2.dp.toPx()))
        }
        // Leave the highlighted control uncovered so its real gesture recognizer receives the event.
        @Composable fun shield(x:Float,y:Float,w:Float,h:Float) {
            if (w>0 && h>0) Box(Modifier.offset { IntOffset(x.toInt(),y.toInt()) }
                .size(with(density){w.toDp()},with(density){h.toDp()})
                .pointerInput(Unit) { detectTapGestures {} })
        }
        if (!light) {
            shield(0f,0f,width.toFloat(),hole.top)
            shield(0f,hole.bottom,width.toFloat(),height-hole.bottom)
            shield(0f,hole.top,hole.left,hole.height)
            shield(hole.right,hole.top,width-hole.right,hole.height)
        }
        val align = when {
            step==12 -> Alignment.TopCenter
            step==13 -> Alignment.BottomCenter
            area.center.y < height*.45f -> Alignment.BottomCenter
            else -> Alignment.TopCenter
        }
        Column(Modifier.align(align).safeDrawingPadding().padding(horizontal=16.dp,vertical=8.dp)
            .widthIn(max=440.dp).fillMaxWidth().background(Sheet,Tile).padding(horizontal=14.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("INDEX_IT   ${order.indexOf(step)+1}/${order.size}",Modifier.weight(1f),style=Mono,color=Signal)
                TextButton(onClick=finish) { Text(tr("Skip")) }
            }
            Text(tr(text),Modifier.padding(bottom=12.dp),color=Ink,style=MaterialTheme.typography.bodyMedium)
        }
    }
}

internal fun practicePoster(dir: java.io.File): String {
    val file = java.io.File(dir, "titanic-lesson.jpg")
    val image = android.graphics.Bitmap.createBitmap(640,900,android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(image)
    val paint = android.graphics.Paint(1)
    paint.shader = android.graphics.LinearGradient(0f,0f,0f,900f,0xff163453.toInt(),0xffedb78e.toInt(),android.graphics.Shader.TileMode.CLAMP)
    canvas.drawPaint(paint)
    paint.shader=null
    paint.color=0xffffeac1.toInt()
    canvas.drawCircle(424f,363f,159f,paint)
    paint.typeface=android.graphics.Typeface.DEFAULT_BOLD
    paint.textAlign=android.graphics.Paint.Align.CENTER
    paint.textSize=99f
    canvas.drawText("TITANIC",320f,144f,paint)
    paint.textSize=32f
    canvas.drawText("1 9 9 7",320f,202f,paint)
    paint.color=0xff11263a.toInt()
    canvas.drawRect(0f,685f,640f,900f,paint)
    for(i in 0..3) {
        val x=143f+i*80
        canvas.drawRect(x,440f-i*10,x+41,570f,paint)
        paint.color=0xffdf6949.toInt()
        canvas.drawRect(x,468f-i*10,x+41,566f,paint)
        paint.color=0xff11263a.toInt()
    }
    canvas.drawRect(90f,522f,485f,607f,paint)
    canvas.drawPath(android.graphics.Path().apply {
        moveTo(20f,584f);lineTo(610f,513f);lineTo(504f,712f);lineTo(93f,712f);close()
    },paint)
    paint.color=0xffffeac1.toInt()
    repeat(15) { canvas.drawCircle(100f+it*29,614f-it*3,6f,paint) }
    for(i in 0..4) canvas.drawRect(110f+i*36,731f+i*30,530f-i*36,737f+i*30,paint)
    file.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.JPEG,94,it) }
    image.recycle()
    return file.absolutePath
}
