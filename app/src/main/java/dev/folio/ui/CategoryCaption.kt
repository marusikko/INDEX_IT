package dev.folio.ui

import androidx.compose.animation.core.*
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
            text = { OutlinedTextField(draft, { draft = it.take(Category.MAX_LENGTH) }, singleLine = true, shape = Tile) },
            confirmButton = { TextButton(enabled = draft.isNotBlank(), onClick = {
                rename(draft.trim()); dialog = false
            }) { Text(tr("Save")) } },
            dismissButton = { TextButton(onClick = { dialog = false }) { Text(tr("Cancel")) } })
    }
    val glow by rememberInfiniteTransition(label = "Title").animateFloat(0f,1f,
        infiniteRepeatable(tween(2200),RepeatMode.Reverse),label = "Pulse")
    val signature = Mono.copy(fontSize = 13.sp, brush = Brush.horizontalGradient(listOf(
        lerp(Ink,Signal,glow),lerp(Signal,Ink,glow),lerp(Ink,Signal,glow))))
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
    if (order == Order.SCORE) return
    Canvas(Modifier.size(19.dp)) {
        scale(size.width/20f, pivot = Offset.Zero) {
            fun line(a:Int,b:Int,c:Int,d:Int) = drawLine(color,Offset(a.toFloat(),b.toFloat()),
                Offset(c.toFloat(),d.toFloat()),1.55f,StrokeCap.Round)
            if (order == Order.NAME) {
                line(1,9,4,2); line(4,2,7,9); line(2,7,6,7)
                line(1,12,7,12); line(7,12,1,19); line(1,19,7,19)
                line(14,3,14,17); line(10,13,14,17); line(18,13,14,17)
            } else {
                line(6,12,6,4); line(10,10,10,2); line(14,10,14,4); line(18,12,18,7)
                line(6,12,2,9); line(2,9,2,12); line(2,12,8,18)
                line(8,18,15,18); line(15,18,18,12)
            }
        }
    }
}
