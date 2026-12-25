package dev.folio.ui

import android.content.Context
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import dev.folio.data.CategoryIcon
import androidx.compose.foundation.shape.CircleShape
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.ui.text.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import dev.folio.data.Category
import dev.folio.data.Entry
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.roundToInt

@Composable
fun Library(
    shelf: Shelf,
    change: (Selection) -> Unit,
    toggle: (Long) -> Unit,
    open: (Long) -> Unit,
    move: (Long,String) -> Unit,
    remove: (Long) -> Unit,
    profile: () -> Unit,
    add: () -> Unit,
    artwork: () -> Unit,
    arrange: (List<String>) -> Unit, rename: (String,String) -> Unit,
    addTab: (String?) -> Unit, removeTab: (String) -> Unit, purgeTab: (String) -> Unit,
    setIcon: (String,CategoryIcon) -> Unit,
    reorder: (String, List<Long>) -> Unit
) {
    if (!shelf.ready) return
    var preview by remember { mutableStateOf<CollectionImage?>(null) }
    val guide = LocalGuide.current
    LaunchedEffect(guide) { guide?.target = if (shelf.selection.categoryId == "MOVIE") "GAME" else "MOVIE" }
    preview?.let { SharePoster(it) { preview=null } }
    val artMode = LocalArtwork.current
    val filter = shelf.selection
    val tabs = shelf.categories
    val tabIds = tabs.map { it.id }
    val pager = key(tabIds) { rememberPagerState(initialPage = shelf.selectedIndex) { tabIds.size } }
    val scope = rememberCoroutineScope()
    val tick = rememberTick()
    var editing by remember(filter.categoryId, filter.order, filter.query, filter.favorites, filter.status) { mutableStateOf(false) }
    val onPageChange by rememberUpdatedState { page: Int ->
        val selected = tabs[page.coerceIn(tabs.indices)]
        if (selected.id != filter.categoryId) {
            change(filter.copy(categoryId = selected.id))
        }
    }
    LaunchedEffect(pager) {
        pager.interactionSource.interactions.collect { if (it is DragInteraction.Start && tabs.size > 1) tick() }
    }
    LaunchedEffect(pager, shelf.selectedIndex, tabs.map { it.id }) {
        if (pager.settledPage != shelf.selectedIndex) pager.scrollToPage(shelf.selectedIndex)
        snapshotFlow { pager.settledPage }.drop(1).collect { onPageChange(it) }
    }

    var moving by remember { mutableStateOf<Entry?>(null) }
    moving?.let { entry ->
        AlertDialog(onDismissRequest={moving=null},containerColor=Sheet,
            title={Text(tr("Move to"))},
            text={Column {
                tabs.filter { it.id != entry.categoryId }.forEach { destination ->
                    TextButton(onClick={
                        moving=null
                        editing=false
                        move(entry.id,destination.id)
                    }) {
                        CategoryMark(destination.icon,{0f},accent=true)
                        Text(destination.displayTitle(),Modifier.padding(start=12.dp))
                    }
                }
            }},
            confirmButton={TextButton(onClick={moving=null}){Text(tr("Cancel"))}})
    }
    var pendingDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    pendingDelete?.let { id ->
        shelf.all.firstOrNull { it.id == id }?.let { entry ->
            ConfirmDelete(entry, dismiss = { pendingDelete = null }) {
                pendingDelete = null
                if (shelf.itemsFor(entry.categoryId).size == 1) editing = false
                remove(entry.id)
            }
        }
    }
    BackHandler(enabled = filter.query.isNotEmpty() && pendingDelete == null) { change(filter.copy(query = "")) }
    BackHandler(enabled = editing && pendingDelete == null) { editing = false }
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("library-grid", Context.MODE_PRIVATE) }
    var listMode by remember(guide) { mutableStateOf(guide == null && preferences.getBoolean("list", false)) }
    var cellWidth by remember(preferences) { mutableFloatStateOf(preferences.getFloat("cell-width", 0f)) }
    val focus = LocalFocusManager.current
    var target by remember(pager) { mutableStateOf<Int?>(null) }
    var cinema by remember { mutableStateOf<CinemaSession?>(null) }
    val liquid = rememberLiquidEnabled()
    Surface(Modifier.fillMaxSize(), color = Paper, contentColor = Ink) {
        val safe = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        val space = safe.asPaddingValues()
        val statusHeight = if (glass) space.calculateTopPadding() else 0.dp
        val navHeight = if (glass) space.calculateBottomPadding() else 0.dp
        val edges = if (glass) Modifier.windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal))
            else Modifier.safeDrawingPadding()
        Box(edges, contentAlignment = Alignment.TopCenter) {
            BoxWithConstraints(Modifier.widthIn(max = 1100.dp).fillMaxSize()) {
                val width = (maxWidth.value - 28).coerceAtLeast(1f)
                val maxColumns = maxOf(6, ((width + 8) / 82).toInt())
                val minColumns = minOf(2, maxColumns)
                val columns = if (listMode) 1 else (if (cellWidth > 0) (width / cellWidth).roundToInt()
                    else ((width + 14) / 117).toInt()).coerceIn(minColumns, maxColumns)
                val resize by rememberUpdatedState { delta: Int ->
                    val next = (columns + delta).coerceIn(minColumns, maxColumns)
                    if (!listMode && next != columns && !editing) {
                        cellWidth = width / next
                        preferences.edit().putFloat("cell-width", cellWidth).apply()
                    }
                    !listMode && next != columns && !editing
                }
                val compact = width / columns < 143 * LocalDensity.current.fontScale
                val short = maxHeight - statusHeight - navHeight < 420.dp
                val page = pager.currentPage.coerceIn(tabs.indices)
                val count = shelf.itemsFor(tabs[page].id).size
                val totalHeight = if (short) 74.dp else 118.dp
                val header = if (short) 54.dp else 74.dp
                val pixels = with(LocalDensity.current) { (totalHeight + if (glass) header + statusHeight else 0.dp).toPx() }
                val scrolls = remember(pixels, overcast, tabs.map { it.id }, filter.status, filter.query, filter.favorites, filter.order) {
                    List(tabs.size) { CountScroll(pixels, overcast) }
                }
                // Keep their lazy viewports ready on phones with enough RAM.
                val neighbors = remember(context, tabs.size) {
                    val memory = context.getSystemService(android.app.ActivityManager::class.java)
                    if (memory.isLowRamDevice || memory.memoryClass < 192) minOf(1,tabs.lastIndex) else tabs.lastIndex
                }
                val active = target?.takeIf { it in tabs.indices } ?: page
                LaunchedEffect(guide?.step) { if (guide?.sample != null) listMode=false }
                val footer = if (short) 62.dp else 82.dp
                val animateDots = cinema == null && preview == null
                val motion = if (liquid) rememberLiquidMotion(maxWidth, maxHeight,
                    if (animateDots) rememberLiquidTilt() else null, animateDots) else null
                if (motion != null) {
                    LiquidBackdrop(motion, Modifier.matchParentSize(), header, if (editing) 0.dp else footer)
                }
                val layer = if (glass && !glass2) androidx.compose.ui.graphics.rememberGraphicsLayer() else null
                val scene = remember(layer) { layer?.let { ShelfScene(it) } }
                Box(Modifier.fillMaxSize().liquidInput(motion)) {
                    val inset = if (glass) 0.dp else header
                    val lower = if (editing || glass) 0.dp else footer
                    Box(Modifier.fillMaxSize().padding(top = inset, bottom = lower)
                        .recordShelf(scene)
                        .then(if (glass) Modifier.glassSky() else Modifier.clip(RoundedCornerShape(24.dp)))
                        .then(if (motion == null && !glass) Modifier.background(Sheet) else Modifier)
                        .padding(horizontal = 14.dp)) {
                    Box(Modifier.padding(top = if (glass) header + statusHeight else 0.dp)) {
                        PixelTotal(count, totalHeight - 26.dp, scrolls[page], motion, header)
                        CategoryCaption(tabs[page], totalHeight, scrolls[page]) { rename(tabs[page].id,it) }
                    }
                    key(tabIds) {
                    HorizontalPager(
                        state = pager,
                        beyondViewportPageCount = neighbors,
                        key = { tabIds[it] },
                        userScrollEnabled = !editing,
                        modifier = Modifier.fillMaxSize()
                            .offset { IntOffset(0, (pixels - scrolls[page].hidden).roundToInt()) }

                            .semantics {
                                customActions = buildList {
                                    if (columns < maxColumns) add(CustomAccessibilityAction(tr("Smaller covers")) { resize(1) })
                                    if (columns > minColumns) add(CustomAccessibilityAction(tr("Larger covers")) { resize(-1) })
                                }
                            },
                        pageSpacing = 16.dp,
                        verticalAlignment = Alignment.Top
                    ) { index ->
                        val category = tabs[index]
                        val entries = shelf.itemsFor(category.id)
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            val distance = kotlin.math.abs(pager.currentPage - index + pager.currentPageOffsetFraction)
                                .coerceIn(0f, 1f)
                            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                            alpha = if (distance >= 1f) 0f else 1f - distance * .24f
                            scaleX = 1f - distance * .035f
                            scaleY = scaleX
                        }) {
                            if (entries.isEmpty()) {
                                EmptyPage(category, filter, change)
                            } else key(filter.order, filter.query, filter.favorites, filter.status) {
                                val grid = rememberLazyGridState()
                                val zoom by rememberUpdatedState<(Int, Offset) -> Unit> { direction, point ->
                                    if (!listMode && !editing && guide == null && cinema == null) {
                                        if (direction < 0 && columns == minColumns) {
                                            val cell = grid.layoutInfo.visibleItemsInfo.filter { it.key is Long }
                                                .minByOrNull {
                                                    val dx = point.x - it.offset.x - it.size.width/2f
                                                    val dy = point.y - it.offset.y - grid.layoutInfo.beforeContentPadding - it.size.height/2f
                                                    dx*dx + dy*dy
                                                }
                                            val start = entries.indexOfFirst { it.id == cell?.key }.coerceAtLeast(0)
                                            cinema = CinemaSession(entries,start,grid,filter.order == Order.DATE)
                                            tick()
                                        } else resize(direction)
                                    }
                                }
                                var pivot by remember { mutableStateOf(Offset.Zero) }
                                var pinch by remember { mutableFloatStateOf(1f) }
                                val pinchScale = animateFloatAsState(pinch, spring(1f, 950f), label = "Pinch")
                                val enabled by rememberUpdatedState(!listMode && !editing && guide == null && cinema == null)
                                Box(Modifier.nestedScroll(scrolls[index]).resizeGrid({ factor, center ->
                                    if (enabled && factor != 1f) pivot = center
                                    pinch = if (enabled) 1f + (factor - 1f) * .7f else 1f
                                }) { step, at -> zoom(step,at) }.graphicsLayer {
                                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(
                                        (pivot.x / size.width.coerceAtLeast(1f)).coerceIn(0f,1f),
                                        (pivot.y / size.height.coerceAtLeast(1f)).coerceIn(0f,1f))
                                    scaleX = pinchScale.value
                                    scaleY = scaleX
                                }) {
                                ShelfGrid(
                                    listMode, grid, entries, columns, compact, filter.order == Order.SHELF,
                                    editing = editing && index == page, edit = {
                                        if (it) focus.clearFocus()
                                        editing = it
                                    },
                                    dated = filter.order == Order.DATE,
                                    move = if (tabs.size > 1) { entry -> moving=entry } else null,
                                    shareMonth = { label, items ->
                                        tick()
                                        preview = CollectionImage(category.displayTitle()+" · "+label,items,artMode,
                                            tr(filter.status?.label ?: "All"),filter.order,filter.favorites,listMode)
                                    },
                                    open = open, toggle = toggle, requestDelete = { pendingDelete = it },
                                    saveOrder = { reorder(category.id, it) }
                                )
                                }
                            }
                        }
                    }
                    }
                    }
                    if (glass) Spacer(Modifier.matchParentSize().systemShade(statusHeight, navHeight))
                    CompositionLocalProvider(LocalShelfScene provides scene) {
                    Box(Modifier.fillMaxWidth().padding(top = statusHeight)) {
                    Toolbar(filter, listMode, short, header, { editing = false; profile() }, change,
                        count, editing, { editing = false }, artwork, {
                            tick()
                            val category=tabs[page]
                            val visible = shelf.itemsFor(category.id).filterNot { it.id == PRACTICE_ID }
                            preview = CollectionImage(category.displayTitle(),
                                visible.ifEmpty { listOfNotNull(guide?.sample) }, artMode,
                                tr(filter.status?.label ?: "All"), filter.order, filter.favorites, listMode)
                        }) {
                        editing = false
                        listMode = !listMode
                        guide?.advance(4,6)
                        if (guide == null) preferences.edit().putBoolean("list",listMode).apply()
                    }
                    }
                    if (!editing) {
                        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = navHeight).height(footer)
                            .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center) {
                            Box(Modifier.width(56.dp).then(if (glass) Modifier.height(48.dp).padding(horizontal = 4.dp)
                                .shadow(6.dp, CircleShape).frost(CircleShape).glassPane(CircleShape, strength = .60f) else Modifier), contentAlignment = Alignment.Center) {
                                Ribbon(if (filter.favorites) tr("Show all") else tr("Favorites only"), filter.favorites, header = true) {
                                    change(filter.copy(favorites = !filter.favorites))
                                }
                            }
                            CategoryRail(tabs, tabs[active].id, modifier = Modifier.weight(1f, fill = false)
                                .widthIn(max = (minOf(4,tabs.size+1)*64+10).dp), arrange = arrange, setIcon = setIcon,
                                archived = shelf.archived, addTab = addTab, removeTab = removeTab, purgeTab = purgeTab, onSelect = { selected ->
                                tick()
                                guide?.advance(0,1)
                                val dest = tabs.indexOf(selected)
                                target = dest
                                scope.launch {
                                    try { pager.animateScrollToPage(dest, animationSpec = tween(330)) }
                                    finally { if (target == dest) target = null }
                                }
                            })
                            Box(Modifier.width(56.dp), contentAlignment = Alignment.CenterEnd) {
                                Box(Modifier.guide(6)) { AddButton(add) }
                            }
                        }
                    }
                    }
                }
            }
        }
        cinema?.let { session ->
            Cinema(session, close={cinema=null}, open={ cinema=null; open(it) })
        }
    }
}

// Intercept only multi-touch. A single finger still belongs to the pager, grid or tile.
// Keep consuming after one finger lifts to avoid opening an entry at the end of a pinch.
internal fun Modifier.resizeGrid(onScale: (Float, Offset) -> Unit = { _, _ -> }, onStep: (Int, Offset) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var pinching = false
        var accumulated = 1f
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                pinching = true
                val delta = event.calculateZoom()
                if (delta.isFinite() && delta > 0f) accumulated *= delta
                if (accumulated < .82f || accumulated > 1.22f) {
                    onStep(if (accumulated < 1f) 1 else -1,event.calculateCentroid())
                    accumulated = 1f
                }
                val center = event.calculateCentroid(useCurrent = true)
                if (center.x.isFinite() && center.y.isFinite()) onScale(accumulated, center)
            } else if (pinching) onScale(1f, Offset.Zero)
            if (pinching) event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}

@Composable
private fun Modifier.chromeCapsule(): Modifier = if (glass2) shadow(2.dp,CircleShape).frost(CircleShape).glassPane(CircleShape,strength=.68f) else if (overcast) background(Paper, CircleShape) else if (glass) shadow(5.dp, CircleShape)
    .frost(CircleShape).glassPane(CircleShape, strength = .63f) else this

@Composable
private fun Toolbar(filter: Selection, listMode: Boolean, short: Boolean, height: Dp, profile: () -> Unit,
    change: (Selection) -> Unit, count: Int, editing: Boolean, done: () -> Unit, artwork: () -> Unit, share: () -> Unit, switchLayout: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(height).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center) {
        Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.chromeCapsule(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.guide(3)) { FilterButton(filter, count, change) }
            Box(Modifier.guide(4)) { Tool(if (listMode) Symbol.GRID else Symbol.LIST, if (listMode) tr("Grid") else tr("List"), action = switchLayout) }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.chromeCapsule(), verticalAlignment = Alignment.CenterVertically) {
                if (editing) TextButton(onClick = done) { Text(tr("Done"), color = Signal) }
                else {
                    val drawn = LocalArtwork.current
                    Box(Modifier.guide(5)) { Tool(if (drawn) Symbol.DISC else Symbol.BRUSH, if (drawn) tr("Original covers") else tr("Drawn covers"),
                        action = artwork) }
                    IconButton(onClick = profile, modifier = Modifier.semantics { contentDescription = tr("Profile and settings") }) {
                        Avatar(Modifier.size(36.dp))
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 105.dp), contentAlignment = Alignment.Center) {
            val guide = LocalGuide.current

            val onShare by rememberUpdatedState(share)
            var holding by remember { mutableStateOf(false) }
            val progress = remember { Animatable(0f) }
            val duration = androidx.compose.ui.platform.LocalViewConfiguration.current.longPressTimeoutMillis.toInt()
            LaunchedEffect(holding) {
                progress.snapTo(0f)
                if (holding) progress.animateTo(1f, tween(duration, easing = LinearEasing))
            }
            Box(Modifier.chromeCapsule().then(if (glass) Modifier.padding(horizontal = 8.dp) else Modifier).heightIn(min=44.dp).guide(7).pointerInput(guide) {
                detectTapGestures(
                    onPress = {
                        holding = true
                        try { tryAwaitRelease() } finally { holding = false }
                    },
                    onLongPress = { holding = false; onShare(); guide?.advance(7,14) }
                )
            }.graphicsLayer {
                val t = progress.value
                val shake = kotlin.math.sin((2f*t + 3f*t*t)*6.2831855f) * t
                rotationZ = 3f * shake
                translationX = 2.dp.toPx() * shake
            },contentAlignment=Alignment.Center) { BrandTitle(short) }
        }
    }
}

@Composable
private fun EmptyPage(category: Category, filter: Selection, change: (Selection) -> Unit) {
    val filtered = filter.status != null || filter.favorites || filter.query.isNotBlank()
    Column(
        Modifier.fillMaxSize().padding(top = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(if (filtered) tr("No matches") else tr("Nothing here yet"), style = Mono)
        if (filtered) {
            TextButton(onClick = { change(Selection(categoryId = category.id, order = filter.order)) }) {
                Text(tr("Clear filters"))
            }
        }
    }
}

@Composable
private fun AddButton(add: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) .88f else 1f, spring(dampingRatio = .65f, stiffness = 650f), label = "Add press"
    )
    val shape = CircleShape
    Box(
        Modifier.size(48.dp).trackPlus().graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(if (glass) 8.dp else 2.dp, shape).frost(shape).glassPane(shape, Signal, .89f)
            .semantics { contentDescription = tr("Add entry") }
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = add)
            .drawBehind {
                val half = 12.dp.toPx()
                val stroke = 3.dp.toPx()
                drawLine(Color.White, center - Offset(half, 0f), center + Offset(half, 0f), stroke)
                drawLine(Color.White, center - Offset(0f, half), center + Offset(0f, half), stroke)
            }
    )
}

@Composable
private fun BrandTitle(short: Boolean) {
    val pulse by rememberInfiniteTransition(label = "Brand").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "Underscore")
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val size = minOf(if (short) 18f else 22f, maxWidth.value / (5.1f * LocalDensity.current.fontScale))
        val style = Mono.copy(fontSize = size.sp, letterSpacing = (-1).sp, fontWeight = FontWeight.Bold)
        Box(Modifier.logoDestination(size.sp)) {
            Text("INDEX_IT", style = style, maxLines = 1)
            Text("     _", color = Signal, style = style, maxLines = 1,
                modifier = Modifier.graphicsLayer { alpha = pulse })
        }
    }
}

@Composable
fun ConfirmDelete(entry: Entry, dismiss: () -> Unit, remove: () -> Unit) =
    DeletePrompt(tr("Delete entry?"), "«${entry.title}» " + tr("This cannot be undone."), dismiss, remove)

@Composable
private fun DeletePrompt(title: String, message: String, dismiss: () -> Unit, remove: () -> Unit) {
    val tick = rememberTick()
    AlertDialog(
        onDismissRequest = dismiss,
        shape = RoundedCornerShape(20.dp), containerColor = Sheet,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(message,
            maxLines = 5, overflow = TextOverflow.Ellipsis) },
        dismissButton = { TextButton(onClick = dismiss) { Text(tr("Cancel"), color = Ink) } },
        confirmButton = {
            Button(onClick = {
                tick()
                remove()
            }, shape = Tile) { Text(tr("Delete")) }
        }
    )
}

