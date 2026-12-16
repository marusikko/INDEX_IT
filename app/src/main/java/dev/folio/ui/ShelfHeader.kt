package dev.folio.ui

import androidx.compose.animation.core.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.focus.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.folio.data.Stage
import kotlin.math.*

internal class CountScroll(val limit: Float) : NestedScrollConnection {
    var hidden by mutableFloatStateOf(0f)
    private fun consume(dy: Float): Offset {
        val old = hidden
        hidden = (old - dy).coerceIn(0f, limit)
        return Offset(0f, old-hidden)
    }
    override fun onPreScroll(available: Offset, source: NestedScrollSource) =
        if (available.y < 0) consume(available.y) else Offset.Zero
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
        if (available.y > 0) consume(available.y) else Offset.Zero
}

internal val digitRows = listOf("75557","26227","71747","71717","55711","74717","74757","71111","75757","75717")

@Composable
internal fun PixelTotal(count: Int, height: Dp, scroll: CountScroll) {
    val progress = remember { Animatable(1f) }
    var before by remember { mutableIntStateOf(count) }
    var after by remember { mutableIntStateOf(count) }
    LaunchedEffect(count) {
        if (after != count) {
            before = after
            after = count
            progress.snapTo(0f)
            progress.animateTo(1f, tween(470, easing = LinearEasing))
        }
    }
    val oldDigits = remember(before) { before.toString().padStart(2,'0') }
    val newDigits = remember(after) { after.toString().padStart(2,'0') }
    Canvas(Modifier.fillMaxWidth().height(height).clip(androidx.compose.ui.graphics.RectangleShape)
        .semantics { contentDescription = "$count entries" }) {
        val collapse = scroll.hidden / scroll.limit
        if (collapse >= 1f) return@Canvas
        val t = progress.value
        val text = if (t < .43f) oldDigits else newDigits
        val unit = min(size.height*.142f, size.width/(text.length*4+1))
        val left = center.x - (4*text.length-1)*unit*.5f
        text.forEachIndexed { col, digit ->
            digitRows[digit.digitToInt()].forEachIndexed { row, bits ->
                repeat(3) { x ->
                    if (bits.digitToInt() and (4 shr x) != 0) {
                        val seed = (col*79 + row*17 + x*31)%43 / 43f
                        val phase = if (t < .43f) (t-seed*.15f)/.28f else 1-(t-.43f-seed*.22f)/.35f
                        val spread = max(phase.coerceIn(0f,1f), (collapse*(1.75f+seed)-.08f).coerceIn(0f,1f))
                        val side = unit * .89f * (1-spread)
                        val cx = left + (col*4+x+.5f + (seed-.5f)*4*spread)*unit
                        val cy = size.height*.5f-scroll.hidden*.76f + (row-2 + (seed-.5f)*3*spread)*unit
                        drawRect(Signal, Offset(cx-side/2,cy-side/2), Size(side,side), alpha = 1-spread)
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterMark(stage: Stage?) {
    if (stage != null) StageMark(stage, 13.dp)
    else {
        val pulse = rememberInfiniteTransition(label = tr("All")).animateFloat(.36f, 1f,
            infiniteRepeatable(tween(1700), RepeatMode.Reverse), label = "All pulse")
        Canvas(Modifier.size(13.dp)) { drawRect(Signal, alpha = pulse.value) }
    }
}

@Composable
internal fun FilterButton(filter: Selection, count: Int, change: (Selection) -> Unit) {
    val guide = LocalGuide.current
    var open by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf(false) }
    val tick = rememberTick()
    Box {
        Row(Modifier.height(42.dp).clip(CircleShape).background(Sheet)
            .semantics { contentDescription = "Filter: ${filter.status?.label?.let(::tr) ?: "All"}, $count entries" }
            .clickable { search = filter.query.isNotEmpty(); open = true }.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            FilterMark(filter.status)
            Text(count.toString(), style = Mono, fontSize = if (count > 999) 13.sp else 17.sp,
                fontWeight = FontWeight.Bold, maxLines = 1)
        }
        DropdownMenu(open, { open = false; guide?.advance(3,4) }, modifier = Modifier.width(332.dp),shape = Tile, containerColor = Sheet) {
            val border = Muted.copy(.28f)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Column(Modifier.weight(1.08f)) {
                    (listOf(null) + Stage.entries).forEach { status ->
                        Row(Modifier.fillMaxWidth().height(47.dp).clickable {
                            tick(); change(filter.copy(status = status)); open = false; guide?.advance(3,4)
                        }.padding(horizontal = 14.dp),verticalAlignment = Alignment.CenterVertically) {
                            FilterMark(status)
                            Spacer(Modifier.width(10.dp))
                            Text(status?.label?.let(::tr) ?: tr("All"),fontSize = 14.sp,color = if (filter.status == status) Signal else Ink)
                        }
                    }
                }
                VerticalDivider(color = border)
                Column(Modifier.weight(1f)) {
                    Order.entries.forEach { order ->
                        Box(Modifier.fillMaxWidth().height(47.dp).clickable {
                            change(filter.copy(order = order)); open = false; guide?.advance(3,4)
                        }.padding(start = 15.dp), contentAlignment = Alignment.CenterStart) {
                            Row(Modifier.fillMaxWidth().padding(end = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                val tint = if (order == filter.order) Signal else Ink
                                Text(tr(order.label), Modifier.weight(1f), style = Mono, fontSize = 12.sp, color = tint)
                                SortMark(order, tint)
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = border)
            AnimatedContent(search,label = "Search field") { expanded ->
                if (!expanded) Tool(Symbol.SEARCH,tr("Search by title")) { search = true }
                else {
                    val focus = remember { FocusRequester() }
                    OutlinedTextField(filter.query, { change(filter.copy(query = it)) },
                        Modifier.fillMaxWidth().padding(8.dp).focusRequester(focus), singleLine = true,shape = Tile,
                        placeholder = { Text(tr("Search by title")) },
                        trailingIcon = { Tool(Symbol.CLOSE, tr("Clear search")) {
                            change(filter.copy(query = "")); search = false
                        } },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { open = false; guide?.advance(3,4) }))
                    LaunchedEffect(Unit) { focus.requestFocus() }
                }
            }
        }
    }
}
@Composable
internal fun Counter(count: Int) {
    val text = count.toString().padStart(2, '0')
    Canvas(Modifier.size((20*text.length-5).dp,25.dp)) {
        val u = size.height/5
        text.forEachIndexed { i, n ->
            digitRows[n.digitToInt()].forEachIndexed { row, bits ->
                repeat(3) { col ->
                    if (bits.digitToInt() and (4 shr col) != 0)
                        drawRect(Signal, Offset((4*i+col)*u,row*u),Size(u*.86f,u*.86f))
                }
            }
        }
    }
}
