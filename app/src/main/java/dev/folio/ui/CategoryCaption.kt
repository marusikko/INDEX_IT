package dev.folio.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import dev.folio.data.*
import kotlin.math.roundToInt

internal fun Category.displayTitle() = when (kind) {
    Kind.GAME -> tr("My games")
    Kind.MOVIE -> tr("My movies")
    Kind.BOOK -> tr("My books")
    Kind.CUSTOM -> if (label == "Custom") tr("My new list") else label
}

@Composable
internal fun CategoryCaption(category: Category, height: Dp, scroll: CountScroll, rename: (String) -> Unit) {
    val editable = category.kind == Kind.CUSTOM
    val title = category.displayTitle()
    var dialog by rememberSaveable { mutableStateOf(false) }
    if (dialog && editable) {
        var draft by rememberSaveable { mutableStateOf(title) }
        AlertDialog(onDismissRequest = { dialog = false }, containerColor = Sheet,
            title = { Text(tr("List name")) },
            text = { OutlinedTextField(draft, { draft = it.take(Category.MAX_LENGTH) }, singleLine = true, shape = Tile, colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent)) },
            confirmButton = { TextButton(enabled = draft.isNotBlank(), onClick = {
                rename(draft.trim()); dialog = false
            }) { Text(tr("Save")) } },
            dismissButton = { TextButton(onClick = { dialog = false }) { Text(tr("Cancel")) } })
    }
    val signature = Mono.copy(fontSize = 13.sp, color = Signal)
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.BottomCenter) {
        Row(Modifier.offset { IntOffset(0,(-scroll.hidden*.76f).roundToInt()) }
            .drawWithContent {
                val fraction = scroll.hidden / scroll.limit
                if (fraction == 0f) drawContent()
                else if (fraction < .65f) {
                    val mask = Path()
                    val unit = 5.dp.toPx()
                    for (x in 0..(size.width/unit).toInt()) for (y in 0..(size.height/unit).toInt()) {
                        val seed = (x*79+y*31)%43 / 43f
                        val inset = ((fraction*(1.75f+seed)-.08f).coerceIn(0f,1f))*unit/2
                        mask.addRect(Rect(x*unit+inset,y*unit+inset,(x+1)*unit-inset,(y+1)*unit-inset))
                    }
                    clipPath(mask) { this@drawWithContent.drawContent() }
                }
            }.then(if (editable) Modifier.clickable { dialog = true } else Modifier)
            .padding(horizontal = 10.dp).height(36.dp).padding(bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f,fill=false),style = signature,maxLines = 1,overflow = TextOverflow.Ellipsis)
            if (editable) Canvas(Modifier.padding(start = 7.dp).size(13.dp)) {
                val d = size.width/14
                drawLine(Ink,Offset(3*d,11*d),Offset(11*d,3*d),3*d)
                drawLine(Signal,Offset(12*d,2*d),Offset(13*d,d),3*d)
                drawCircle(Ink,d,Offset(d,13*d))
            }
        }
    }
}

@Composable
internal fun SortMark(order: Order, color: Color) {
    Canvas(Modifier.size(19.dp)) {
        scale(size.width/20f, pivot = Offset.Zero) {
            fun line(a:Int,b:Int,c:Int,d:Int) = drawLine(color,Offset(a.toFloat(),b.toFloat()),
                Offset(c.toFloat(),d.toFloat()),1.55f,StrokeCap.Round)
            sortLines(order, ::line)
        }
    }
}

internal fun sortLines(order: Order, line: (Int,Int,Int,Int) -> Unit) {
    if (order == Order.DATE) {
        line(1,4,19,4); line(19,4,19,19); line(19,19,1,19); line(1,19,1,4)
        line(1,8,19,8); line(6,1,6,6); line(14,1,14,6)
        line(5,12,7,12); line(10,12,12,12); line(5,15,7,15)
        return
    }
    if (order == Order.NAME) {
        line(1,9,4,2); line(4,2,7,9); line(2,7,6,7)
        line(1,12,7,12); line(7,12,1,19); line(1,19,7,19)
    } else if (order == Order.SCORE) {
        line(1,3,3,1); line(3,1,3,8)
        line(6,1,9,1); line(9,1,9,8); line(9,8,6,8); line(6,8,6,1)
        line(3,14,5,12); line(5,12,5,19); line(3,19,7,19)
    } else {
        line(6,12,6,4); line(10,10,10,2); line(14,10,14,4); line(18,12,18,7)
        line(6,12,2,9); line(2,9,2,12); line(2,12,8,18)
        line(8,18,15,18); line(15,18,18,12)
    }
    if (order != Order.SHELF) {
        line(15,3,15,17); line(11,13,15,17); line(19,13,15,17)
    }
}

