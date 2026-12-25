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

internal class CountScroll(val limit: Float, private val elastic: Boolean = false) : NestedScrollConnection {
    var hidden by mutableFloatStateOf(0f)
    var pull by mutableFloatStateOf(0f)
        private set
    private fun consume(dy: Float): Offset {
        val old = hidden
        hidden = (old - dy).coerceIn(0f, limit)
        return Offset(0f, old-hidden)
    }
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (elastic && pull > 0f && available.y < 0f && source == NestedScrollSource.UserInput) {
            val used = minOf(pull / .45f, -available.y)
            pull = (pull - used * .45f).coerceAtLeast(0f)
            return Offset(0f, -used)
        }
        return if (available.y < 0) consume(available.y) else Offset.Zero
    }
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y > 0) {
            if (elastic && hidden == 0f && source == NestedScrollSource.UserInput) {
                pull = (pull + available.y * .45f).coerceAtMost(limit * .8f)
                return Offset(0f, available.y)
            }
            return consume(available.y)
        }
        return Offset.Zero
    }
    override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity,
        available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
        if (pull > 0f) {
            androidx.compose.animation.core.animate(pull, 0f,
                animationSpec = spring(dampingRatio = .78f, stiffness = 320f)) { value, _ -> pull = value }
            pull = 0f
        }
        return androidx.compose.ui.unit.Velocity.Zero
    }
}

internal val digitRows = listOf("75557","26227","71747","71717","55711","74717","74757","71111","75757","75717")

@Composable
internal fun PixelTotal(count: Int, height: Dp, scroll: CountScroll, motion: LiquidMotion?, header: Dp) {
    if (glass2) return SatinTotal(count,height,scroll)
    if (overcast) {
        OvercastTotal(count, Modifier.fillMaxWidth().height(height), scroll)
        return
    }
    if (glass) {
        GlassTotal(count, Modifier.fillMaxWidth().height(height), scroll)
        return
    }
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
        if (motion != null) {
            drawLiquidTotal(motion, header.value, text, t, scroll.hidden, collapse)
            return@Canvas
        }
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
        Row(Modifier.height(42.dp).then(if (glass) Modifier else Modifier.background(Sheet, CircleShape)).clip(CircleShape)
            .semantics { contentDescription = "Filter: ${filter.status?.label?.let(::tr) ?: "All"}, $count entries" }
            .clickable { search = filter.query.isNotEmpty(); open = true }.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            FilterMark(filter.status)
            Text(count.toString(), style = Mono, fontSize = if (count > 999) 13.sp else 17.sp,
                fontWeight = FontWeight.Bold, maxLines = 1)
        }
        val bubble = androidx.compose.foundation.shape.RoundedCornerShape(26.dp)
        DropdownMenu(open, { open = false; guide?.advance(3,4) }, modifier = Modifier.width(if (glass) 352.dp else 332.dp),
            shape = if (glass) bubble else Tile, containerColor = Sheet) {
            val border = if (glass) Ink.copy(.13f) else Muted.copy(.28f)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Column(Modifier.weight(1.08f)) {
                    (listOf(null) + Stage.entries).forEach { status ->
                        val active = filter.status == status
                        val button = if (glass) Modifier.glassFilterChoice(active) else Modifier.height(47.dp)
                        Row(Modifier.fillMaxWidth().then(button).clickable {
                            tick(); change(filter.copy(status = status)); open = false; guide?.advance(3,4)
                        }.padding(horizontal = if (glass) 9.dp else 14.dp),verticalAlignment = Alignment.CenterVertically) {
                            FilterMark(status)
                            Spacer(Modifier.width(10.dp))
                            Text(status?.label?.let(::tr) ?: tr("All"), fontSize = 14.sp, lineHeight = 17.sp,
                                fontWeight = if (glass && active) FontWeight.SemiBold else null,
                                color = if (active) Signal else Ink)
                        }
                    }
                }
                VerticalDivider(color = border)
                Column(Modifier.weight(1f)) {
                    Order.entries.forEach { order ->
                        val active = order == filter.order
                        val button = if (glass) Modifier.glassFilterChoice(active) else Modifier.height(47.dp)
                        Box(Modifier.fillMaxWidth().then(button).clickable {
                            change(filter.copy(order = order)); open = false; guide?.advance(3,4)
                        }.padding(start = if (glass) 9.dp else 15.dp), contentAlignment = Alignment.CenterStart) {
                            Row(Modifier.fillMaxWidth().padding(end = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                val tint = if (order == filter.order) Signal else Ink
                                Text(tr(order.label), Modifier.weight(1f),
                                    style = if (glass) MaterialTheme.typography.bodyMedium else Mono,
                                    fontWeight = if (glass && active) FontWeight.SemiBold else null,
                                    fontSize = if (glass) 14.sp else 12.sp, color = tint)
                                SortMark(order, tint)
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = border)
            AnimatedContent(search,label = "Search field") { expanded ->
                if (!expanded && glass) {
                    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 8.dp)
                        .glassPane(CircleShape, strength = .48f).clip(CircleShape)
                        .clickable { search = true }.heightIn(min = 48.dp).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val color = Muted
                        Canvas(Modifier.size(18.dp)) {
                            val u = size.width / 18
                            drawCircle(color, 6f * u, Offset(7f * u, 7f * u),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(1.75f * u))
                            drawLine(color, Offset(11.5f * u, 11.5f * u), Offset(17f * u, 17f * u), 1.75f * u, StrokeCap.Round)
                        }
                        Text(tr("Search by title"), color = Muted, fontSize = 14.sp)
                    }
                } else if (!expanded) Tool(Symbol.SEARCH,tr("Search by title")) { search = true }
                else {
                    val focus = remember { FocusRequester() }
                    OutlinedTextField(filter.query, { change(filter.copy(query = it)) },
                        Modifier.fillMaxWidth().padding(8.dp)
                            .then(if (glass) Modifier.glassPane(bubble, strength = .55f) else Modifier)
                            .focusRequester(focus), singleLine = true,shape = if (glass) bubble else Tile,
                        colors = if (glass) glassOutlineColors() else OutlinedTextFieldDefaults.colors(),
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
    if (glass2) {
        Text(count.toString(), color = Signal, fontWeight = FontWeight.SemiBold, fontSize = 21.sp)
        return
    }

    if (overcast) { OvercastTotal(count, Modifier.size(44.dp, 25.dp)); return }
    val text = count.toString().padStart(2, '0')
    val width = (20*text.length-5).dp
    if (glass) {
        GlassTotal(count, Modifier.size(width, 25.dp))
        return
    }
    val motion = if (rememberLiquidEnabled()) rememberLiquidMotion(width, 25.dp, null, scale = .28f) else null
    Canvas(Modifier.size(width,25.dp).liquidInput(motion)) {
        if (motion != null) {
            drawLiquidTotal(motion, 0f, text, 1f, 0f, 0f)
            return@Canvas
        }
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

