package dev.folio.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import dev.folio.data.Entry
import dev.folio.data.Kind

private fun LazyGridItemInfo.hasPoint(point: Offset) =
    point.x >= offset.x && point.x < offset.x + size.width &&
        point.y >= offset.y && point.y < offset.y + size.height

private class Landing(val id: Long, val from: Offset) {
    val fraction = Animatable(1f)
}

private class ShelfDrag(val grid: LazyGridState) {
    var active by mutableStateOf<Long?>(null)
    var landing by mutableStateOf<Landing?>(null)
    var preview by mutableStateOf<List<Entry>?>(null)
    var pointer by mutableStateOf(Offset.Zero)
    private var grab = Offset.Zero
    private var half = Offset.Zero
    private var initial = emptyList<Entry>()
    private var index = 0

    fun start(cell: LazyGridItemInfo, point: Offset, entries: List<Entry>) {
        landing = null
        initial = entries
        active = cell.key as Long
        index = cell.index
        grab = point - cell.offset.toOffset()
        half = Offset(cell.size.width / 2f, cell.size.height / 2f)
        pointer = point
    }

    fun translation(): Offset {
        val current = grid.layoutInfo.visibleItemsInfo.find { it.key == active } ?: return Offset.Zero
        return pointer - grab - current.offset.toOffset()
    }

    fun move(point: Offset) {
        pointer = point
        val layout = grid.layoutInfo
        val center = pointer - grab + half
        val hit = Offset(center.x.coerceIn(0f, layout.viewportSize.width.toFloat() - 1),
            center.y.coerceIn(0f, layout.viewportSize.height.toFloat() - 1))
        val cell = layout.visibleItemsInfo.firstOrNull { it.hasPoint(hit) } ?: return
        val list = preview ?: initial
        if (cell.index == index || cell.index !in list.indices || cell.key == active) return
        // Pin the viewport when its first key moves so the grid doesn't follow that item.
        if (grid.firstVisibleItemIndex in minOf(index, cell.index)..maxOf(index, cell.index)) {
            grid.requestScrollToItem(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset)
        }
        preview = list.toMutableList().apply { add(cell.index, removeAt(index)) }
        index = cell.index
    }

    fun finish(commit: Boolean, save: (List<Long>) -> Unit) {
        val id = active ?: return
        if (commit) {
            landing = Landing(id, translation())
            val ordered = preview
            if (ordered != null && ordered != initial) save(ordered.map { it.id })
        } else preview = initial
        active = null
        initial = emptyList()
    }
}

@Composable
private fun ScrollAtEdge(drag: ShelfDrag) {
    val density = LocalDensity.current
    LaunchedEffect(drag.active) {
        if (drag.active == null) return@LaunchedEffect
        val threshold = with(density) { 68.dp.toPx() }
        val speed = with(density) { 780.dp.toPx() }
        var last = withFrameNanos { it }
        while (drag.active != null) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1_000_000_000f).coerceAtMost(.05f)
            last = now
            if (drag.active == null) break
            val y = drag.pointer.y
            val height = drag.grid.layoutInfo.viewportSize.height.toFloat()
            val edge = minOf(threshold, height * .24f)
            if (edge <= 0) continue
            val direction = when {
                y < edge -> (y - edge) / edge
                y > height - edge -> (y - height + edge) / edge
                else -> 0f
            }
            if (direction == 0f) continue
            val delta = drag.grid.scrollBy(direction.coerceIn(-1f, 1f) * speed * dt)
            if (drag.active != null && delta != 0f) drag.move(drag.pointer)
        }
    }
}

@Composable
internal fun ShelfGrid(
    listMode: Boolean, grid: LazyGridState, entries: List<Entry>, columns: Int, compact: Boolean, manual: Boolean,
    editing: Boolean, edit: (Boolean) -> Unit, open: (Long) -> Unit,
    dated: Boolean, move: ((Entry)->Unit)?, shareMonth: (String,List<Entry>)->Unit,
    toggle: (Long) -> Unit, requestDelete: (Long) -> Unit, saveOrder: (List<Long>) -> Unit
) {
    val cellFraction = key(listMode) {
        animateFloatAsState(1f / columns, spring(.94f, 470f), label = "Grid cell width")
    }
    val drag = remember(grid, columns) { ShelfDrag(grid) }
    val tick = rememberTick()
    val editMode by rememberUpdatedState(editing)
    val onEdit by rememberUpdatedState(edit)
    val persist by rememberUpdatedState(saveOrder)
    val visible = drag.preview ?: entries
    val shown by rememberUpdatedState(visible)
    LaunchedEffect(entries) {
        if (drag.active == null) drag.preview = null
    }
    val landing = drag.landing
    LaunchedEffect(landing) {
        if (landing != null) {
            landing.fraction.animateTo(0f, spring(dampingRatio = .83f, stiffness = 460f))
            drag.landing = null
        }
    }
    ScrollAtEdge(drag)
    val jitter = if (editing) {
        rememberInfiniteTransition(label = "Shelf edit").animateFloat(
            -1f, 1f, infiniteRepeatable(tween(116, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "Rock covers"
        )
    } else null

    // Capture at grid level: the item under the finger can be recycled as the grid scrolls.
    Box(Modifier.fillMaxSize().pointerInput(drag, manual) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val cell = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.hasPoint(down.position) }
                ?: return@awaitEachGesture
            if (cell.key !is Long) return@awaitEachGesture
            val alreadyEditing = editMode
            if (!alreadyEditing) {
                awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                if (!manual) {
                    tick(); onEdit(true)
                    // A hold under a non-manual sort must not turn into a tap when released.
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    return@awaitEachGesture
                }
                if (grid.isScrollInProgress) return@awaitEachGesture
            } else {
                if (!manual) return@awaitEachGesture
                val button = 46.dp.toPx()
                if (down.position.x > cell.offset.x + cell.size.width - button &&
                    down.position.y < cell.offset.y + button) return@awaitEachGesture
                // After entering edit mode, another card follows a drag without a second hold.
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val finger = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    if (!finger.pressed || finger.isConsumed || event.changes.size > 1) return@awaitEachGesture
                    if ((finger.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                        finger.consume()
                        break
                    }
                } while (true)
            }
            if (shown.getOrNull(cell.index)?.id != cell.key) return@awaitEachGesture
            tick()
            drag.start(cell, down.position, shown)
            if (!alreadyEditing) onEdit(true)
            var commit = false
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (event.changes.size > 1 || finger.isConsumed) break
                    finger.consume()
                    if (!finger.pressed) {
                        commit = true
                        break
                    }
                    drag.move(finger.position)
                }
            } finally {
                drag.finish(commit, persist)
            }
        }
    }) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns), state = grid,
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (listMode) 0.dp else if (compact) 12.dp else 18.dp),
            contentPadding = PaddingValues(top = 9.dp, bottom = if (glass) 100.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() else 36.dp)
        ) {
            fun LazyGridScope.section(rows: List<Entry>) {
            itemsIndexed(rows, key = { _, entry -> entry.id }, contentType = { _, _ -> listMode }) { index, entry ->
                val held = drag.active == entry.id
                val released = landing?.takeIf { it.id == entry.id }
                val lifted = held || released != null
                val moves = if (lifted) Modifier.zIndex(1f)
                    else if (editing || !listMode) Modifier.animateItem(fadeInSpec = null, placementSpec = spring(dampingRatio = .94f, stiffness = 470f), fadeOutSpec = null)
                    else Modifier
                LibraryItem(
                    entry, compact, columns >= 5, editing, held, listMode, { ((index-grid.firstVisibleItemIndex).coerceIn(0,20))*39 },
                    moves.then(if (entry.id==PRACTICE_ID) Modifier.guide(9) else Modifier).graphicsLayer {
                        scaleX = cellFraction.value * columns
                        scaleY = scaleX
                        // Only the poster, not the title and rating below it, defines the wobble pivot.
                        transformOrigin = when {
                            !editing -> TransformOrigin(0f, 0f)
                            listMode || size.height == 0f -> TransformOrigin.Center
                            else -> TransformOrigin(.5f, .5f * minOf(size.width / .71f, size.height) / size.height)
                        }
                        val shift = when {
                            held -> drag.translation()
                            released != null -> released.from * released.fraction.value
                            else -> Offset.Zero
                        }
                        translationX = shift.x
                        translationY = shift.y
                        rotationZ = if (held) 0f else (jitter?.value ?: 0f) *
                            (if (entry.id % 2L == 0L) .84f else -.91f)
                    }.semantics {
                        if (manual) {
                            onLongClick(tr("Reorder shelf")) { tick(); edit(true); true }
                            customActions = buildList {
                                fun moveBy(delta: Int) {
                                    val ids = visible.map { it.id }.toMutableList()
                                    ids.add(index + delta, ids.removeAt(index))
                                    saveOrder(ids)
                                }
                                if (index > 0) add(CustomAccessibilityAction(tr("Move earlier")) { moveBy(-1); true })
                                if (index < visible.lastIndex) add(CustomAccessibilityAction(tr("Move later")) { moveBy(1); true })
                            }
                        }
                    },
                    open = { if (editing) edit(false) else open(entry.id) },
                    move = move?.let { action -> { action(entry) } },
                    requestDelete = { requestDelete(entry.id) }, toggle = { toggle(entry.id) }
                )
            }
            }
            if (!dated) section(visible) else {
                visible.groupBy { it.finishedOn?.take(7) }.forEach { (month, rows) ->
                    item(key="month-$month", span={GridItemSpan(maxLineSpan)}) {
                        val label = monthLabel(month)
                        MonthHeader(label) { shareMonth(label,rows) }
                    }
                    section(rows)
                }
            }
        }
    }
}

@Composable
private fun LibraryItem(
    entry: Entry,
    compact: Boolean,
    tiny: Boolean,
    editing: Boolean,
    held: Boolean, listMode: Boolean, delay: () -> Int,
    modifier: Modifier,
    open: () -> Unit,
    move: (() -> Unit)?,
    requestDelete: () -> Unit,
    toggle: () -> Unit
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        when { held -> 1.052f; pressed && !editing -> .96f; else -> 1f }, spring(dampingRatio = .74f, stiffness = 650f),
        label = "Cover press"
    )
    val bookmark = if (entry.favorite) "Remove ${entry.title} from favorites" else "Save ${entry.title}"
    val stage = tr(entry.stage.label)
    Column(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = interactions, indication = null, role = Role.Button,
                onClickLabel = if (editing) "Finish editing" else "Open ${entry.title}", onClick = open
            )
    ) {
        if (listMode) {
            Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(start = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (editing && move != null) MoveButton(move) else StageMark(entry.stage)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(entry.title, fontWeight = FontWeight.SemiBold, maxLines = 1,overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(7.dp))
                    Row(Modifier.semantics { contentDescription = stage + ", " + (entry.rating ?: 0) + "/10" },
                        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(10) { i ->
                            Spacer(Modifier.size(11.dp).then(if (i < (entry.rating ?: 0)) Modifier.background(Signal)
                                else Modifier.border(1.dp,Muted.copy(.55f))))
                        }
                    }
                }
                Text(entry.rating?.let { "$it/10" } ?: "—", style = Mono)
                if (editing) TrashButton("Delete ${entry.title}",requestDelete)
                else Box(Modifier.padding(top=8.dp)) { Ribbon(bookmark,entry.favorite,toggle=toggle) }
            }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper))
            return@Column
        }
        Box {
            MovingPoster(entry, delay = delay)
            if (editing && move != null && !tiny) MoveButton(move)
            androidx.compose.animation.AnimatedVisibility(
                editing, Modifier.align(Alignment.TopEnd),
                enter = scaleIn(initialScale = .65f) + fadeIn(), exit = scaleOut() + fadeOut()
            ) {
                TrashButton("Delete ${entry.title}", requestDelete)
            }
            if (!editing && !tiny) Ribbon(bookmark, entry.favorite, Modifier.align(Alignment.TopEnd), toggle = toggle)
        }
        if (tiny) {
            if (editing && move != null) MoveButton(move)
            else Row(Modifier.fillMaxWidth().padding(top=4.dp),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically) {
                StageMark(entry.stage,8.dp)
                Text(entry.rating?.toString() ?: "–",style=Mono,fontSize=11.sp,color=if(entry.favorite) Signal else Ink)
            }
            return@Column
        }
        Row(
            Modifier.padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    entry.title, fontSize = if (compact) 13.sp else 16.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (!compact) {
                    val metadata = when (entry.kind) {
                        Kind.GAME -> entry.platform
                        Kind.MOVIE -> entry.minutes?.let { "$it " + tr("min") }
                        Kind.BOOK -> entry.author
                        Kind.CUSTOM -> null
                    }
                    if (!metadata.isNullOrBlank()) {
                        Text(metadata, style = Mono, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            StageMark(entry.stage, if (compact) 11.dp else 12.dp)
            if (compact) {
                Spacer(Modifier.weight(1f).semantics { contentDescription = stage })
            } else {
                Text(stage, Modifier.weight(1f).padding(start = 6.dp), style = Mono,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            entry.rating?.let { Text("$it/10", style = Mono, fontWeight = FontWeight.Bold) }
        }
    }
}
