package dev.folio.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import dev.folio.data.*
import java.time.*
import java.time.format.TextStyle
import java.util.*
import kotlinx.coroutines.launch

@Composable
private fun Wheel(items:List<String>, initial:Int, modifier:Modifier, selected:(Int)->Unit) {
    val list=rememberLazyListState(initial)
    val scope=rememberCoroutineScope()
    val callback by rememberUpdatedState(selected)
    val index by remember { derivedStateOf {
        val info=list.layoutInfo
        val middle=(info.viewportStartOffset+info.viewportEndOffset)/2
        info.visibleItemsInfo.minByOrNull { kotlin.math.abs(it.offset+it.size/2-middle) }?.index ?: initial
    } }
    val tick = rememberTick()
    var previous by remember { mutableIntStateOf(initial) }
    LaunchedEffect(index,items.size) {
        if (index != previous) tick()
        previous = index
        callback(index.coerceIn(items.indices))
    }
    LazyColumn(modifier.height(200.dp),state=list,contentPadding=PaddingValues(vertical=80.dp),
        flingBehavior=rememberSnapFlingBehavior(list)) {
        items(items.size) { i ->
            Box(Modifier.fillMaxWidth().height(40.dp).clickable { scope.launch { list.animateScrollToItem(i) } },
                contentAlignment=Alignment.Center) {
                Text(items[i],color=if (index==i) Signal else Muted, fontSize=if(index==i) 16.sp else 14.sp,
                    textAlign=TextAlign.Center,maxLines=1)
            }
        }
    }
}

@Composable
internal fun WheelDate(value:String?, dismiss:()->Unit, choose:(String)->Unit) {
    val start=LocalDate.parse(value ?: LocalDate.now().toString())
    var year by remember { mutableIntStateOf(start.year) }
    var month by remember { mutableIntStateOf(start.monthValue) }
    var day by remember { mutableIntStateOf(start.dayOfMonth) }
    val length=YearMonth.of(year,month).lengthOfMonth()
    val years=remember { (minOf(1900,start.year)..maxOf(start.year,LocalDate.now().year+10)).map { it.toString() } }
    val months=remember(language) { Month.values().map { it.getDisplayName(TextStyle.FULL_STANDALONE,Locale.forLanguageTag(language)) } }
    AlertDialog(onDismissRequest=dismiss,containerColor=Sheet,shape=Tile,
        text={Box(contentAlignment=Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(40.dp).then(
                if (glass) Modifier.glassPane(CircleShape, tint = Signal, strength = .12f)
                else Modifier.background(Signal.copy(.09f),Tile)
            ))
            Row {
                key(length) { Wheel((1..length).map { it.toString() },minOf(day,length)-1,Modifier.weight(.8f)) { day=it+1 } }
                Wheel(months,month-1,Modifier.weight(1.9f)) { month=it+1 }
                Wheel(years,years.indexOf(year.toString()),Modifier.weight(1.2f)) { year=years[it].toInt() }
            }
        }},
        confirmButton={TextButton(onClick={choose(LocalDate.of(year,month,minOf(day,length)).toString())}){Text(tr("Save"),color=Signal)}},
        dismissButton={TextButton(onClick=dismiss){Text(tr("Cancel"))}})
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun HistoryNotes(entry:Entry, save:(String,Boolean)->Unit) {
    var raw by rememberSaveable(entry.id) { mutableStateOf(entry.history ?: "[]") }
    val notes=remember(raw) { decodeNotes(raw) }
    var picker by remember { mutableStateOf<RepeatNote?>(null) }
    var pending by remember { mutableStateOf<RepeatNote?>(null) }
    var removal by remember { mutableStateOf<RepeatNote?>(null) }
    var recent by remember { mutableStateOf<String?>(null) }
    val label=when(entry.kind) {
        Kind.GAME -> "Add playthrough"
        Kind.MOVIE -> "Add rewatch"
        Kind.BOOK -> "Add reread"
        Kind.CUSTOM -> "New entry"
    }
    fun commit(updated:List<RepeatNote>,flush:Boolean=true) {
        raw=encodeNotes(updated)
        save(raw,flush)
    }
    fun put(note:RepeatNote) {
        if(notes.none { it.id==note.id }) recent=note.id
        commit(notes.filterNot { it.id==note.id }+note)
    }
    fun confirm(note:RepeatNote) {
        if (entry.finishedOn!=null && note.date<entry.finishedOn) pending=note else put(note)
    }
    picker?.let { note -> WheelDate(note.date,{picker=null}) { picker=null;confirm(note.copy(date=it)) } }
    pending?.let { note ->
        AlertDialog(onDismissRequest={pending=null},containerColor=Sheet,
            text={Text(tr(when(entry.kind) {
                Kind.GAME -> "This date is earlier than the original playthrough. Keep it?"
                Kind.MOVIE -> "This date is earlier than the original viewing. Keep it?"
                Kind.BOOK -> "This date is earlier than the original reading. Keep it?"
                Kind.CUSTOM -> "This date is earlier than the original date. Keep it?"
            }))},
            confirmButton={TextButton(onClick={pending=null;put(note)}){Text(tr("Save"))}},
            dismissButton={TextButton(onClick={pending=null}){Text(tr("Cancel"))}})
    }
    removal?.let { note ->
        AlertDialog(onDismissRequest={removal=null},containerColor=Sheet,
            text={Text(tr("Delete entry?")+" · "+localDateLabel(note.date))},
            confirmButton={TextButton(onClick={removal=null;commit(notes.filterNot { it.id==note.id })}){Text(tr("Delete"),color=Signal)}},
            dismissButton={TextButton(onClick={removal=null}){Text(tr("Cancel"))}})
    }
    notes.forEach { note -> key(note.id) {
        val progress=remember { Animatable(if (recent==note.id) 0f else 1f) }
        LaunchedEffect(Unit) { progress.animateTo(1f,tween(480)) }
        Box(Modifier.padding(vertical=14.dp).fillMaxWidth((progress.value*2).coerceAtMost(1f)).height(1.dp).background(Muted.copy(.45f)))
        Column(Modifier.fillMaxWidth().alpha((progress.value*1.5f-.5f).coerceIn(0f,1f))) {
            Row(Modifier.fillMaxWidth().combinedClickable(onClick={picker=note},onLongClick={removal=note})
                .heightIn(min=44.dp),verticalAlignment=Alignment.CenterVertically) {
                SortMark(Order.DATE,Signal)
                Text(localDateLabel(note.date),Modifier.padding(start=12.dp),color=Muted,style=Mono)
            }
            Description(entry.copy(description=note.text)) { text,flush ->
                val latest=decodeNotes(raw)
                if (latest.any { it.id==note.id }) commit(latest.map { if (it.id==note.id) it.copy(text=text) else it },flush)
            }
        }
    } }
    TextButton(onClick={confirm(RepeatNote(UUID.randomUUID().toString(),LocalDate.now().toString()))},
        modifier = if (glass) Modifier.padding(top = 10.dp).glassPane(CircleShape, strength = .53f)
            .padding(horizontal = 6.dp) else Modifier) {
        Text("+",color=Signal,fontSize=23.sp)
        Text(tr(label),Modifier.padding(start=8.dp),color=Ink)
    }
}
