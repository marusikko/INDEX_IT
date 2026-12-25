package dev.folio.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.folio.data.Entry
import kotlinx.coroutines.*

private val colors = listOf(0xff171719,0xff62626a,0xffb9babe,0xffffffff,
    0xffdf3028,0xffff8841,0xffffcf38,0xff875634,
    0xff266646,0xff71c85c,0xff27b7ac,0xff8ddfff,
    0xff2569ec,0xff352a80,0xff944fde,0xfff367a7).map { Color(it) }
private val widths = listOf(5f,14f,32f,70f)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PaintCover(entry: Entry, busy: Boolean, back: () -> Unit, save: (Bitmap) -> Unit) {
    val lesson = LocalGuide.current
    var hint by remember { mutableIntStateOf(-1) }
    LaunchedEffect(hint) { if(hint>=0) { delay(1800); hint = -1 } }
    val state = viewModel<DrawingState>()
    LaunchedEffect(entry.id) { state.load(entry.drawingPath) }
    var color by rememberSaveable { mutableIntStateOf(0) }
    var width by rememberSaveable { mutableIntStateOf(1) }
    var erasing by rememberSaveable { mutableStateOf(false) }
    var bucket by rememberSaveable { mutableStateOf(false) }
    var clear by remember { mutableStateOf(false) }
    LaunchedEffect(state.dirty) { if(state.dirty) lesson?.advance(12,13) }
    val locked = busy || state.working || state.touching
    var trace by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableIntStateOf(-1) }
    var cancel by remember { mutableStateOf(false) }
    val tick = rememberTick()
    fun leave() {
        if (!locked) { if (state.dirty) cancel = true else back() }
    }
    BackHandler { leave() }
    if (clear) AlertDialog(onDismissRequest = { clear = false },
        title = { Text(tr("Clear canvas?")) }, text = { Text(tr("All strokes will be erased. You can undo this before saving.")) },
        confirmButton = { TextButton(onClick = { clear = false; state.clear() }) { Text(tr("Clear")) } },
        dismissButton = { TextButton(onClick = { clear = false }) { Text(tr("Cancel")) } })
    if (cancel) AlertDialog(onDismissRequest = { cancel = false }, title = { Text(tr("Discard changes?")) },
        text = { Text(tr("Your last saved cover will be kept.")) },
        confirmButton = { TextButton(onClick = back) { Text(tr("Discard")) } },
        dismissButton = { TextButton(onClick = { cancel = false }) { Text(tr("Keep drawing")) } })
    Surface(Modifier.fillMaxSize(), color = Paper, contentColor = Ink) {
        Column(Modifier.glassSky().safeDrawingPadding().padding(horizontal = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            val bitmap = state.image
            Row(Modifier.fillMaxWidth().height(58.dp),verticalAlignment = Alignment.CenterVertically) {
                Tool(Symbol.CLOSE,tr("Close canvas"),action = ::leave)
                Text(tr("Draw cover"),Modifier.weight(1f),fontSize = 19.sp)
                Button(modifier=Modifier.guide(13), enabled = bitmap != null && state.dirty && !locked,
                    onClick = { bitmap?.let(save) }, shape = Tile) { Text(tr("Save")) }
            }
            Box(Modifier.fillMaxWidth().weight(1f).guide(12),contentAlignment = Alignment.Center) {
                if (bitmap != null) {
                    DrawingCanvas(entry,state,bitmap,busy,trace,colors[color].toArgb(),widths[width],erasing,bucket)
                } else CircularProgressIndicator()
            }
            val labels = listOf(tr("Brush size"),tr("Brush color"),tr("Eraser"),tr("Onion skin"),tr("Fill"),tr("Undo"),tr("Redo"),tr("Clear canvas"))
            Column(Modifier.then(if (glass) Modifier.glassPane(Tile, strength = .30f) else Modifier).padding(vertical = 6.dp)) {
                listOf(listOf(1,4,5,6),listOf(0,2,3,7)).forEach { row ->
                Row(Modifier.widthIn(max = 420.dp).fillMaxWidth().height(62.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                row.forEach { i ->
                    val label = labels[i]
                    val enabled = !locked && bitmap != null && when (i) {
                        5 -> state.canUndo
                        6 -> state.canRedo
                        else -> true
                    }
                    Box {
                        val active = when(i) { 2 -> erasing; 3 -> trace; 4 -> bucket; else -> menu == i }
                        val tint = if (active) Sheet else Ink
                        Box(Modifier.then(if (i==3) Modifier.guide(11) else Modifier).size(52.dp).alpha(if (enabled) 1f else .32f).clip(CircleShape).glassPane(CircleShape, if (active) Ink else Sheet)
                            .semantics { contentDescription = label; selected = active }.combinedClickable(role = Role.Button, onLongClick = { tick(); hint=i },onClick = {
                                if (!enabled) return@combinedClickable
                                tick()
                                when (i) {
                                    2 -> { erasing = !erasing; bucket = false }
                                    3 -> { trace = !trace; lesson?.advance(11,12) }
                                    4 -> { bucket = !bucket; erasing = false }
                                    5 -> state.step(false)
                                    6 -> state.step(true)
                                    7 -> clear = true
                                    else -> menu = i
                                }
                            }),contentAlignment = Alignment.Center) {
                            Canvas(Modifier.size(26.dp)) {
                                val d = size.width/26
                                when (i) {
                                    0 -> drawCircle(tint,(3+width*3)*d)
                                    1 -> { drawCircle(colors[color]); drawCircle(Muted,12.4f*d,style=Stroke(d)) }
                                    4 -> {
                                        rotate(-42f, Offset(11*d,13*d)) {
                                            drawRoundRect(tint,Offset(4*d,7*d),Size(14*d,13*d),
                                                CornerRadius(2*d),style=Stroke(2*d))
                                            drawRect(colors[color],Offset(5*d,14*d),Size(12*d,5*d))
                                            drawLine(tint,Offset(11*d,11*d),Offset(11*d,d),2*d)
                                        }
                                        drawCircle(Signal,2.4f*d,Offset(22*d,20*d))
                                    }
                                    5,6 -> scale(if (i == 5) 1f else -1f,1f) {
                                        fun line(x: Int,y: Int,a: Int,b: Int) =
                                            drawLine(tint,Offset(x*d,y*d),Offset(a*d,b*d),2.3f*d,StrokeCap.Round)
                                        line(3,10,9,4); line(3,10,9,16)
                                        drawPath(Path().apply {
                                            moveTo(4*d,10*d); lineTo(16*d,10*d)
                                            quadraticTo(23*d,10*d,23*d,17*d); lineTo(23*d,21*d)
                                        },tint,style=Stroke(2.3f*d,cap=StrokeCap.Round))
                                    }
                                    7 -> {
                                        drawLine(tint,Offset(5*d,5*d),Offset(21*d,21*d),2.3f*d)
                                        drawLine(tint,Offset(21*d,5*d),Offset(5*d,21*d),2.3f*d)
                                    }
                                    2 -> rotate(38f) {
                                        drawRoundRect(tint, Offset(6*d,2*d),Size(14*d,22*d),CornerRadius(3*d),style=Stroke(2*d))
                                        drawLine(tint,Offset(6*d,15*d),Offset(20*d,15*d),2*d)
                                    }
                                    3 -> {
                                        drawPath(Path().apply {
                                            moveTo(13*d,d)
                                            cubicTo(12*d,7*d,3*d,8*d,3*d,16*d)
                                            cubicTo(3*d,27*d,23*d,27*d,23*d,16*d)
                                            cubicTo(23*d,8*d,14*d,7*d,13*d,d); close()
                                        },tint,style=Stroke(2*d))
                                        drawOval(tint,Offset(9*d,10*d),Size(8*d,14*d),style=Stroke(1.6f*d))
                                    }
                                }
                            }
                        }
                        if (hint == i) androidx.compose.ui.window.Popup(
                            alignment=Alignment.TopCenter,
                            offset=IntOffset(0,with(androidx.compose.ui.platform.LocalDensity.current){(-47).dp.roundToPx()})) {
                            Text(label,Modifier.background(Ink,Tile).padding(10.dp),color=Sheet,fontSize=14.sp)
                        }
                        if (i < 2) DropdownMenu(menu == i, { menu = -1 },shape = Tile,containerColor = Sheet) {
                            val options = if (i == 0) widths.indices else colors.indices
                            options.chunked(4).forEach { group ->
                                Row(Modifier.padding(horizontal = 6.dp)) {
                                    group.forEach { j ->
                                        Box(Modifier.size(48.dp).padding(3.dp).clip(Tile)
                                            .background(if (j == (if (i==0) width else color)) Muted.copy(.28f) else Paper)
                                            .semantics { contentDescription = "$label ${j+1}" }
                                            .clickable {
                                                if (i == 0) { width = j; bucket = false } else color = j
                                                erasing = false; menu = -1
                                            }, contentAlignment = Alignment.Center) {
                                            if (i==0) Spacer(Modifier.size((6+6*j).dp).background(Ink,CircleShape))
                                            else Spacer(Modifier.size(29.dp).background(colors[j],RoundedCornerShape(3.dp)))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                }
                }
            }
        }
    }
}
