package dev.folio.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import dev.folio.data.Kind
import java.time.*
import java.time.format.*
import java.util.Locale
import kotlinx.coroutines.delay

internal fun localDateLabel(value:String) = LocalDate.parse(value)
    .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.forLanguageTag(language)))

internal fun monthLabel(month:String?):String {
    if (month == null) return tr("No date")
    val locale = Locale.forLanguageTag(language)
    val pattern = if (language in listOf("ja","zh")) "yyyy年M月" else "LLLL yyyy"
    return YearMonth.parse(month).format(DateTimeFormatter.ofPattern(pattern,locale))
        .replaceFirstChar { it.titlecase(locale) }
}

@Composable
internal fun CompletionDate(kind:Kind, value:String?, change:(String)->Unit) {
    val context = LocalContext.current
    val label = when(kind) {
        Kind.GAME -> "Finished playing"
        Kind.MOVIE -> "Watched on"
        Kind.BOOK -> "Finished reading"
        Kind.CUSTOM -> "By date"
    }
    Row(Modifier.fillMaxWidth().clickable {
        val day = value?.let { LocalDate.parse(it) } ?: LocalDate.now()
        android.app.DatePickerDialog(context,{ _,y,m,d -> change(LocalDate.of(y,m+1,d).toString()) },
            day.year,day.monthValue-1,day.dayOfMonth).show()
    }.heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
        SortMark(Order.DATE,Signal)
        Text(tr(label),Modifier.weight(1f).padding(horizontal=10.dp),style=Mono,color=Muted)
        Text(value?.let { localDateLabel(it) } ?: tr("No date"),color=Ink)
    }
}

@Composable
internal fun NotePrompt(kind:Kind) {
    val prompts = listOf(when(kind) {
        Kind.GAME -> "What stood out in this game?"
        Kind.MOVIE -> "Which scene stayed with you?"
        Kind.BOOK -> "What stayed with you from this book?"
        Kind.CUSTOM -> "What stood out?"
    }, "What surprised you?", "What would you tell a friend?") +
        if (kind != Kind.CUSTOM) listOf("Who was your favorite character?") else emptyList()
    val phrases = remember(kind,language) { prompts.map(::tr).shuffled() }
    var text by remember(phrases) { mutableStateOf(phrases.first()) }
    LaunchedEffect(phrases) {
        var i=0
        while (true) {
            delay(5000)
            while (text.isNotEmpty()) { text=text.dropLast(1); delay(20) }
            i=(i+1)%phrases.size
            for (letter in phrases[i]) { text+=letter; delay(36) }
        }
    }
    Text(text,color=Muted,style=MaterialTheme.typography.bodyLarge)
}

@Composable
internal fun MonthHeader(label:String, share:()->Unit) {
    val action by rememberUpdatedState(share)
    var pressed by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val duration = LocalViewConfiguration.current.longPressTimeoutMillis.toInt()
    LaunchedEffect(pressed) {
        progress.snapTo(0f)
        if (pressed) progress.animateTo(1f,tween(duration,easing=LinearEasing))
    }
    Text(label,Modifier.fillMaxWidth().wrapContentWidth(Alignment.Start).semantics {
        onLongClick { action(); true }
    }.pointerInput(label) {
        detectTapGestures(onPress={ pressed=true; try { tryAwaitRelease() } finally { pressed=false } },
            onLongPress={pressed=false;action()})
    }.graphicsLayer {
        val t=progress.value
        val shake=kotlin.math.sin((2*t+3*t*t)*6.2831855f)*t
        rotationZ=3*shake
        translationX=2.dp.toPx()*shake
    }.padding(vertical=12.dp),style=Mono,color=Ink,fontSize=17.sp)
}

@Composable
internal fun MoveButton(action:()->Unit) {
    IconButton(onClick=action,modifier=Modifier.size(46.dp).semantics { contentDescription=tr("Move to") }) {
        Canvas(Modifier.size(32.dp)) {
            drawRoundRect(Color.White,cornerRadius=CornerRadius(9.dp.toPx()))
            val u=size.width/32
            fun line(x:Int,y:Int,a:Int,b:Int,color:Color=Color.DarkGray) =
                drawLine(color,Offset(x*u,y*u),Offset(a*u,b*u),2*u,StrokeCap.Round)
            line(7,10,11,10);line(11,10,20,22);line(20,22,25,22)
            line(22,19,25,22);line(22,25,25,22)
            line(7,22,11,22,Signal);line(11,22,20,10,Signal);line(20,10,25,10,Signal)
            line(22,7,25,10,Signal);line(22,13,25,10,Signal)
        }
    }
}
