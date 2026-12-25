package dev.folio.ui

import androidx.compose.ui.graphics.toArgb

import android.content.*
import android.graphics.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import dev.folio.data.Entry
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.*

internal data class CollectionImage(val name:String, val entries:List<Entry>, val drawings:Boolean,
    val status:String, val order:Order, val favorites:Boolean, val listMode:Boolean)

internal fun layoutFor(count:Int): Pair<Int,Int> {
    val columns = when {
        count <= 3 -> count.coerceAtLeast(1)
        count <= 9 -> 3
        count <= 24 -> 4
        else -> ceil(sqrt(count / 4.0)).toInt().coerceAtLeast(5)
    }
    val rows = (count+columns-1)/columns
    val width = min(1440, sqrt(7_500_000.0 / (.24 + rows*1.45/columns)).toInt())
    return columns to width
}

private data class PosterPalette(
    val background: Int = Sheet.toArgb(),
    val foreground: Int = Ink.toArgb(),
    val muted: Int = Muted.toArgb(),
    val accent: Int = Signal.toArgb(),
    val cloudy: Boolean = overcast,
    val divider: Int = if (night) 0xff414145.toInt() else 0xffdedee1.toInt()
)

private suspend fun render(context: Context, item: CollectionImage, palette: PosterPalette): File {
    val (columns,gridWidth) = layoutFor(item.entries.size)
    val w = if (item.listMode) 1440 else gridWidth
    val gap = (w*.024f/columns).roundToInt().coerceAtLeast(1)
    val margin = w/32
    val cw = (w-2*margin-(columns-1)*gap)/columns
    val ch = (cw/.71f).toInt()
    val head = w/5
    val text = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.foreground
        textSize = w*.034f
        typeface = Typeface.DEFAULT_BOLD
    }
    val rows = if (!item.listMode) emptyList() else item.entries.map { e ->
        android.text.StaticLayout.Builder.obtain(e.title,0,e.title.length,text,w-2*margin)
            .setIncludePad(false).build()
    }
    val listHeight = head + margin + rows.sumOf { it.height + w/10 }
    val h = if (item.listMode) listHeight else head + ((item.entries.size+columns-1)/columns)*(ch+gap)+margin
    val ratio = minOf(1.0,sqrt(8_000_000.0/(w.toDouble()*h)),60000.0/h)
    val bitmap = Bitmap.createBitmap(ceil(w*ratio).toInt(),ceil(h*ratio).toInt(),Bitmap.Config.ARGB_8888)
    try {
        val c = Canvas(bitmap)
        c.scale(ratio.toFloat(),ratio.toFloat())
        c.drawColor(palette.background)
        if (palette.cloudy) {
            val sky = Paint(Paint.ANTI_ALIAS_FLAG)
            sky.shader = android.graphics.LinearGradient(0f, 0f, 0f, head * 2f,
                if (night) 0xff263b57.toInt() else 0xffc9dcf6.toInt(),
                palette.background, android.graphics.Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), head * 2f, sky)
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.typeface = Typeface.create(Typeface.MONOSPACE,Typeface.BOLD)
        p.color = palette.foreground
        p.textSize = w*.034f
        c.drawText("INDEX_IT",margin.toFloat(),w*.077f,p)
        val digits = item.entries.size.toString().padStart(2,'0')
        val baseline = w*.153f
        val iconCount = (if (item.order != Order.SHELF) 1 else 0) + (if (item.favorites) 1 else 0)
        p.textSize = w*.032f
        val labelWidth = p.measureText(item.status)
        val available = w*(.62f - .053f*iconCount)
        val scale = min(1f,available/(labelWidth+w*.26f))
        val nameWidth = available - labelWidth*scale
        p.textSize = w*.044f
        p.textSize *= min(1f,nameWidth/p.measureText(item.name).coerceAtLeast(1f))
        c.drawText(item.name,margin.toFloat(),baseline,p)
        var xMark = margin + p.measureText(item.name) + w*.021f
        p.textSize = w*.032f*scale
        p.color = palette.muted
        c.drawText(item.status,xMark,baseline,p)
        xMark += p.measureText(item.status) + w*.013f
        val unit = w*.0019f
        if (item.order != Order.SHELF) {
            c.save()
            c.translate(xMark,baseline-unit*17)
            c.scale(unit,unit)
            p.strokeWidth = 1.55f
            p.strokeCap = Paint.Cap.ROUND
            sortLines(item.order) { a,b,d,e -> c.drawLine(a.toFloat(),b.toFloat(),d.toFloat(),e.toFloat(),p) }
            c.restore()
            xMark += w*.053f
        }
        p.color = palette.accent
        if (item.favorites) {
            c.drawPath(Path().apply {
                moveTo(xMark,baseline-17*unit)
                rLineTo(14*unit,0f)
                rLineTo(0f,20*unit)
                rLineTo(-7*unit,-5*unit)
                rLineTo(-7*unit,5*unit)
                close()
            },p)
        }
        val u = min(w*.022f,w*.29f/(digits.length*4))
        if (palette.cloudy) {
            p.textSize = w * .064f
            p.textAlign = Paint.Align.RIGHT
            c.drawText(digits, (w-margin).toFloat(), head * .40f, p)
            p.textAlign = Paint.Align.LEFT
        } else digits.forEachIndexed { i,d ->
            digitRows[d.digitToInt()].forEachIndexed { row,bits ->
                repeat(3) { col -> if (bits.digitToInt() and (4 shr col) != 0) {
                    val x = w-margin-(digits.length*4-1-i*4-col)*u
                    val y = head/2+(row-2.5f)*u
                    c.drawRect(x,y,x+u*.89f,y+u*.89f,p)
                } }
            }
        }
        var top = head.toFloat()
        item.entries.forEachIndexed { i,e ->
            currentCoroutineContext().ensureActive()
            if (item.listMode) {
                val left = margin.toFloat()
                val right = w-left
                p.color = palette.divider
                p.strokeWidth = 2f
                c.drawLine(left,top,right,top,p)
                c.save()
                c.translate(left,top+w*.018f)
                rows[i].draw(c)
                c.restore()
                val y = top+rows[i].height+w*.059f
                p.color = palette.muted
                p.textSize = w*.024f
                c.drawText(tr(e.stage.label),left,y+p.textSize*.36f,p)
                val score = e.rating?.let { "$it/10" } ?: "—/10"
                c.drawText(score,right-p.measureText(score),y+p.textSize*.36f,p)
                repeat(10) { n ->
                    val rated = n < (e.rating ?: 0)
                    p.style = if (rated) Paint.Style.FILL else Paint.Style.STROKE
                    p.color = if (rated) palette.accent else 0xff88888a.toInt()
                    val sx = right-w*.39f + n*w*.028f
                    c.drawRect(sx,y-w*.011f,sx+w*.022f,y+w*.011f,p)
                }
                p.style = Paint.Style.FILL
                top += rows[i].height + w/10
                return@forEachIndexed
            }
            val x = margin+i%columns*(cw+gap)
            val y = head+i/columns*(ch+gap)
            val dst = RectF(x.toFloat(),y.toFloat(),(x+cw).toFloat(),(y+ch).toFloat())
            val path = if (item.drawings) e.drawingPath ?: e.coverPath else e.coverPath
            val image = path?.let {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds=true }
                BitmapFactory.decodeFile(it,options)
                options.inJustDecodeBounds=false
                options.inSampleSize=1
                while (options.outWidth/options.inSampleSize > cw*2 && options.outHeight/options.inSampleSize > ch*2) options.inSampleSize *= 2
                BitmapFactory.decodeFile(it,options)
            }
            c.save()
            c.clipPath(Path().apply { addRoundRect(dst,cw*.07f,cw*.07f,Path.Direction.CW) })
            c.drawColor(if (image != null) Color.WHITE else 0xff353539.toInt())
            if (image != null) {
                val scale = max(cw.toFloat()/image.width,ch.toFloat()/image.height)
                val dx = (image.width*scale-cw)/2
                val dy = (image.height*scale-ch)/2
                c.drawBitmap(image,null,RectF(x-dx,y-dy,x+cw+dx,y+ch+dy),p)
                image.recycle()
            } else {
                p.color = 0xffed493f.toInt()
                c.drawCircle(x+cw*.8f,y+ch*.76f,cw*.28f,p)
                p.color = 0xff171719.toInt()
                for (j in 0..5) c.drawRect(x.toFloat(),y+ch*(.6f+j*.06f),x+cw*.66f,y+ch*(.62f+j*.06f),p)
                p.color = Color.WHITE
                p.textSize = cw*.095f
                e.title.chunked(15).take(8).forEachIndexed { j,line ->
                    c.drawText(line,x+cw*.06f,y+ch*.3f+j*cw*.12f,p)
                }
            }
            c.restore()
        }
        val dir = File(context.cacheDir,"posters").apply { mkdirs() }
        dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis()-86400000 }?.forEach { it.delete() }
        return File.createTempFile("INDEX_IT-", ".jpg",dir).also { file ->
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG,94,it)) }
        }
    } finally { bitmap.recycle() }
}

@Composable
internal fun SharePoster(item: CollectionImage, close:()->Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = remember(night, interfaceTheme) { PosterPalette() }
    var file by remember(item, palette) { mutableStateOf<File?>(null) }
    var failed by remember(item, palette) { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { uri ->
        if (uri != null) scope.launch {
            try { withContext(Dispatchers.IO) {
                checkNotNull(context.contentResolver.openOutputStream(uri)).use { out -> file!!.inputStream().use { it.copyTo(out) } }
            } } catch (_: Exception) { failed=true }
        }
    }
    LaunchedEffect(item, palette) {
        if (item.entries.isNotEmpty()) try { file=withContext(Dispatchers.IO) { render(context,item,palette) } }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed=true }
        catch (_: OutOfMemoryError) { failed=true }
    }
    GlassWindow()
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        Column(Modifier.fillMaxSize().then(if (glass) Modifier.glassPane(androidx.compose.ui.graphics.RectangleShape, strength = .80f).glassSky()
            else Modifier.background(Paper)).safeDrawingPadding().padding(horizontal=16.dp).padding(bottom=62.dp),
            horizontalAlignment=Alignment.CenterHorizontally) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(item.name,Modifier.weight(1f),color=Ink,style=Mono,maxLines=1)
                Tool(Symbol.CLOSE,tr("Close"),action=close)
            }
            Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center) {
                when {
                    failed -> Text(tr("Image unavailable"),color=Ink)
                    item.entries.isEmpty() -> Text(tr("Nothing here yet"),color=Ink)
                    file == null -> CircularProgressIndicator(color=Signal)
                    else -> {
                        val progress = remember { Animatable(0f) }
                        LaunchedEffect(file) { progress.animateTo(1f,tween(570)) }
                        AsyncImage(file,item.name,Modifier.fillMaxSize().graphicsLayer {
                            scaleX = 1.6f-.6f*progress.value
                            scaleY = scaleX
                            alpha = progress.value
                        },contentScale=ContentScale.Fit,onError={failed=true})
                    }
                }
            }
            Row(Modifier.padding(top=10.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                OutlinedButton(enabled=file!=null,onClick={save.launch("INDEX_IT.jpg")}) { Text(tr("Save")) }
                Button(enabled=file!=null,onClick={
                    val uri=FileProvider.getUriForFile(context,context.packageName+".posters",file!!)
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type="image/jpeg"
                        putExtra(Intent.EXTRA_STREAM,uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },null))
                }) { Text(tr("Share")) }
            }
        }
    }
}
