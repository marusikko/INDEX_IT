@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
package dev.folio.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.pager.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.semantics.*
import dev.folio.data.Entry
import kotlinx.coroutines.*
import kotlin.math.abs

internal data class CinemaSession(val entries:List<Entry>,val start:Int,val grid:LazyGridState,val dated:Boolean)

internal fun cinemaIndex(entries:List<Entry>, page:Int, dated:Boolean):Int =
    if (!dated) page else page + entries.take(page+1).distinctBy { it.finishedOn?.take(7) }.size

// Decode a small sample off the main thread. Give saturated midtones more weight than black borders.
private val tones = android.util.LruCache<String,Color>(96)
private fun tone(path:String): Color {
    tones.get(path)?.let { return it }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds=true }
    BitmapFactory.decodeFile(path,options)
    options.inJustDecodeBounds=false
    options.inSampleSize=1
    while (maxOf(options.outWidth,options.outHeight)/options.inSampleSize > 64) options.inSampleSize *= 2
    val bitmap = BitmapFactory.decodeFile(path,options) ?: return Color.DarkGray
    var red=0f; var green=0f; var blue=0f; var sum=0f
    try {
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            val pixel=Color(bitmap.getPixel(x,y))
            val high=maxOf(pixel.red,pixel.green,pixel.blue)
            val chroma=high-minOf(pixel.red,pixel.green,pixel.blue)
            val weight=pixel.alpha*(.03f+chroma*chroma)*high
            red+=pixel.red*weight; green+=pixel.green*weight; blue+=pixel.blue*weight; sum+=weight
        }
    } finally { bitmap.recycle() }
    val total=sum.coerceAtLeast(.001f)
    return Color(red/total,green/total,blue/total).also { tones.put(path,it) }
}

@Composable
internal fun Cinema(session:CinemaSession, close:()->Unit, open:(Long)->Unit) {
    val entries=session.entries
    val pager=rememberPagerState(initialPage=session.start) { entries.size }
    val current=entries[pager.currentPage]
    val drawn=LocalArtwork.current
    val path=if (drawn) current.drawingPath else current.coverPath
    val target by produceState(Color.DarkGray,current.id,path) {
        value=if (path!=null) withContext(Dispatchers.IO) { tone(path) }
            else if (drawn) Color.DarkGray else Color(posterColors[Math.floorMod(current.id-1,posterColors.size.toLong()).toInt()])
    }
    val tint=animateColorAsState(target,tween(480),label="Poster tint")
    val appear=remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    val dismiss by rememberUpdatedState { closing=true }
    BackHandler { dismiss() }
    LaunchedEffect(closing) {
        if (!closing) appear.animateTo(1f,tween(380,easing=FastOutSlowInEasing))
        else {
            val i=cinemaIndex(entries,pager.currentPage,session.dated)
            if (session.grid.layoutInfo.visibleItemsInfo.none { it.index==i }) session.grid.requestScrollToItem(i)
            appear.animateTo(0f,tween(230))
            close()
        }
    }
    val scope=rememberCoroutineScope()
    Box(Modifier.fillMaxSize().graphicsLayer { alpha=appear.value }
        .background(Color(0xff08090b)).clickable(interactionSource=remember { androidx.compose.foundation.interaction.MutableInteractionSource() },indication=null) {}
        .resizeGrid { step,_ -> if (step>0) dismiss() }
        .drawBehind {
            drawRect(Brush.radialGradient(listOf(lerp(Color(0xff15161b),tint.value,.57f),
                lerp(Color(0xff101116),tint.value,.22f),Color(0xff08090b)),
                center=Offset(size.width*.5f,size.height*.43f),radius=size.maxDimension*.68f))
        }) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val coverWidth=minOf(maxWidth*.78f,minOf(maxHeight*.68f,(maxHeight-200.dp).coerceAtLeast(48.dp))*.71f,530.dp)
            val height=coverWidth/.71f
            val gap=minOf(16.dp,maxWidth*.032f)
            val padding=(maxWidth-coverWidth)/2
            val centerY=(maxHeight-height-112.dp)/2
            CompositionLocalProvider(SharedShelf provides null) {
                HorizontalPager(state=pager,contentPadding=PaddingValues(horizontal=padding),
                    pageSpacing=gap,beyondViewportPageCount=1,key={entries[it].id},
                    modifier=Modifier.fillMaxWidth().offset(y=centerY).height(height)) { i ->
                    val item=entries[i]
                    Box(Modifier.fillMaxSize().graphicsLayer {
                        val offset=(i-pager.currentPage-pager.currentPageOffsetFraction).coerceIn(-1f,1f)
                        val depth=abs(offset)
                        val t=appear.value
                        scaleX=(.72f+.28f*t)*(1f-.14f*depth)
                        scaleY=scaleX
                        translationX=-offset*size.width*.09f
                        rotationY=-offset*19f
                        cameraDistance=size.width*5f
                        alpha=1f-.58f*depth
                    }.clip(Tile).clickable {
                        if (i==pager.currentPage) open(item.id)
                        else scope.launch { pager.animateScrollToPage(i) }
                    }) { MovingPoster(item) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(" ${pager.currentPage+1} / ${entries.size}",style=Mono,color=Color.LightGray,
                    modifier=Modifier.weight(1f).padding(start=12.dp))
                IconButton(onClick={dismiss()}) { Text("×",fontSize=30.sp,color=Color.White) }
            }
            val tick = rememberTick()
            IconButton(enabled=entries.size>1, onClick={
                tick()
                val next=(pager.currentPage+kotlin.random.Random.nextInt(1,entries.size))%entries.size
                scope.launch { pager.animateScrollToPage(next) }
            },modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=10.dp).size(52.dp)
                .background(Color.White.copy(.13f),androidx.compose.foundation.shape.CircleShape)
                .semantics { contentDescription=tr("Shuffle") }) {
                Canvas(Modifier.size(26.dp)) {
                    val u=size.width/24
                    fun line(a:Int,b:Int,c:Int,d:Int,color:Color) = drawLine(color,Offset(a*u,b*u),Offset(c*u,d*u),2*u,StrokeCap.Round)
                    val ink=Color.White.copy(if(entries.size>1) 1f else .4f)
                    line(2,6,6,6,ink);line(6,6,16,18,ink);line(16,18,22,18,ink)
                    line(19,15,22,18,ink);line(19,21,22,18,ink)
                    line(2,18,6,18,ink);line(6,18,16,6,ink);line(16,6,22,6,ink)
                    line(19,3,22,6,ink);line(19,9,22,6,ink)
                }
            }
            Crossfade(current,modifier=Modifier.align(Alignment.TopCenter).offset(y=centerY+height+12.dp),
                animationSpec=tween(200),label="Cover rating") { item ->
                Column(Modifier.fillMaxWidth().padding(horizontal=20.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(item.title,color=Color.White,fontSize=18.sp,maxLines=1,overflow=TextOverflow.Ellipsis,textAlign=TextAlign.Center)
                    Row(Modifier.padding(top=7.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                        repeat(10) { i ->
                            Spacer(Modifier.size(11.dp).then(if (i < (item.rating ?: 0)) Modifier.background(Signal)
                                else Modifier.border(1.dp,Color.White.copy(.48f))))
                        }
                        Text(item.rating?.let { "$it/10" } ?: "—/10",Modifier.padding(start=8.dp),style=Mono,color=Color.White)
                    }
                }
            }
        }
    }
}
