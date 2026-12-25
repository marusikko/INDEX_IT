package dev.folio.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import dev.folio.data.Kind
import androidx.compose.foundation.*

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import dev.folio.data.*
import kotlin.math.*

private val glide = Easing { t ->
    val w = 6.9 / .7 * sqrt(1 - .7 * .7)
    if (t <= 0f || t >= 1f) t else
        (1 - exp(-6.9 * t) * (cos(w*t) + 6.9 / w * sin(w*t))).toFloat()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CategoryRail(
    categories: List<Category>, selectedId: String, onSelect: (Category) -> Unit,
    modifier: Modifier = Modifier, arrange: ((List<String>) -> Unit)? = null, setIcon: ((String,CategoryIcon) -> Unit)? = null,
    archived: List<Category> = emptyList(), addTab: ((String?) -> Unit)? = null, removeTab: ((String) -> Unit)? = null, purgeTab: ((String) -> Unit)? = null
) {
    val tour = LocalGuide.current
    val index = categories.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    val position by key(categories.map { it.id }) {
        animateFloatAsState(index.toFloat(), tween(460, easing = glide), label = "Floating selection")
    }
    var picker by remember(categories) { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Category?>(null) }
    var adding by remember { mutableStateOf(false) }
    var permanent by remember { mutableStateOf<Category?>(null) }
    permanent?.let { tab ->
        AlertDialog(onDismissRequest={permanent=null},containerColor=Sheet,
            title={Text(tr("Delete permanently")+" «"+tab.displayTitle()+"»?")},
            text={Text(tr("Permanent list warning"))},
            confirmButton={TextButton(onClick={permanent=null; adding=true; purgeTab?.invoke(tab.id)}) {
                Text(tr("Delete permanently"),color=Signal)
            }},
            dismissButton={TextButton(onClick={permanent=null}) { Text(tr("Cancel")) }})
    }
    val plus = addTab != null && categories.size < 4
    confirm?.let { tab ->
        AlertDialog(onDismissRequest={ confirm=null },containerColor=Sheet,
            title={ Text(tr("Delete")+" «"+tab.displayTitle()+"»?") },
            text={ Text(tr("Add the category again to restore its entries.")) },
            confirmButton={ TextButton(onClick={ confirm=null; removeTab?.invoke(tab.id) }) { Text(tr("Delete"),color=Signal) } },
            dismissButton={ TextButton(onClick={ confirm=null }) { Text(tr("Cancel")) } })
    }
    val tick = rememberTick()
    var moving by remember { mutableIntStateOf(-1) }
    var delta by remember { mutableFloatStateOf(0f) }
    val select by rememberUpdatedState(onSelect)
    val reorder by rememberUpdatedState(arrange)
    val selectedTab by rememberUpdatedState(selectedId)
    val current by rememberUpdatedState(categories)
    val slots = categories.size + if (plus) 1 else 0
    var pitch by remember { mutableFloatStateOf(1f) }
    val target = (moving + (delta / pitch).roundToInt()).coerceIn(categories.indices)
    val shiftSelected by animateFloatAsState(when {
        moving < 0 || index == moving -> 0f
        index in moving + 1..target -> -1f
        index in target until moving -> 1f
        else -> 0f
    }, tween(145), label = "Lens displacement")
    fun lensPosition() = when {
        moving < 0 -> position
        moving == index -> index + delta / pitch
        else -> index + shiftSelected
    }
    val capsule = if (glass2) Modifier.shadow(4.dp,CircleShape).frost(CircleShape).glassPane(CircleShape,strength=.62f)
        else if (overcast) Modifier.clip(CircleShape).background(Paper)
        else if (glass) Modifier.shadow(10.dp, CircleShape).railLens(slots) { lensPosition() }
        .frost(CircleShape).glassPane(CircleShape, strength = .57f)
        else Modifier.clip(CircleShape).background(if (night) Color(0xff343437) else Color(0xfffafafa))
    BoxWithConstraints(modifier.fillMaxWidth().height(58.dp).then(capsule).padding(5.dp)) {
        val step = maxWidth / (categories.size + if (plus) 1 else 0)
        if (overcast || glass2) Box(Modifier.offset { IntOffset((step.toPx() * lensPosition()).roundToInt(),0) }
            .width(step).fillMaxHeight().padding(3.dp)
            .then(if (glass2) Modifier.shadow(2.dp,CircleShape).background(if(night) Color(0xff48484c) else Color.White,CircleShape) else Modifier.background(Signal.copy(alpha=.22f),CircleShape)))
        if (moving < 0 && !glass) Box(Modifier.offset { IntOffset((step.toPx() * position).roundToInt(),0) }
            .width(step).fillMaxHeight().padding(vertical = 3.dp)
            .background(TabBlack, CircleShape))
        val stride = with(androidx.compose.ui.platform.LocalDensity.current) { step.toPx() }
        SideEffect { pitch = stride.coerceAtLeast(1f) }
        val destination = (moving + (delta / stride).roundToInt()).coerceIn(categories.indices)
        Row(Modifier.width(step * categories.size).pointerInput(stride, arrange != null, tour, categories) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val from = (down.position.x / stride).toInt().coerceIn(current.indices)
                val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    val up = waitForUpOrCancellation() ?: return@withTimeoutOrNull false
                    up.consume()
                    if ((up.position - down.position).getDistance() < viewConfiguration.touchSlop &&
                        selectedTab != current[from].id) select(current[from])
                    true
                }
                if (released != null || arrange == null) return@awaitEachGesture
                moving = from
                tick()
                try {
                    val finished = drag(down.id) { change ->
                        delta = (change.position.x - down.position.x)
                            .coerceIn(-from * stride, (current.lastIndex-from)*stride)
                        change.consume()
                    }
                    if (finished) {
                        val to = (from + (delta / stride).roundToInt()).coerceIn(current.indices)
                        if (from != to) {
                            val ids = current.map { it.id }.toMutableList()
                            ids.add(to, ids.removeAt(from))
                            reorder?.invoke(ids)
                            tour?.advance(1,2)
                            tick()
                        } else if (current.size > 1 || current[from].kind == Kind.CUSTOM) picker = current[from].id
                    }
                } finally {
                    moving = -1
                    delta = 0f
                }
            }
        }) {
            categories.forEachIndexed { i, item ->
                val chosen = index == i
                val active by animateFloatAsState(if (chosen) 1f else 0f, tween(205), label = "Icon tint")
                val motion = remember { Animatable(1f) }
                LaunchedEffect(chosen, item.icon) {
                    if (chosen) { motion.snapTo(0f); motion.animateTo(1f, tween(570, easing = LinearEasing)) }
                    else motion.snapTo(1f)
                }
                val shift by animateFloatAsState(when {
                    moving < 0 -> 0f
                    i in (moving+1)..destination -> -stride
                    i in destination until moving -> stride
                    else -> 0f
                }, tween(145), label = "Tab shift")
                Box(Modifier.weight(1f).fillMaxHeight().then(if (arrange != null) Modifier.guide(if (item.kind == Kind.CUSTOM) 2 else if (item.id == tour?.target) 0 else if (item.kind == Kind.BOOK) 1 else -1) else Modifier).zIndex(if (moving == i) 1f else 0f)
                    .graphicsLayer {
                        translationX = if (moving == i) delta else if (moving < 0) 0f else shift
                    }.semantics {
                    selected = chosen
                    contentDescription = item.displayTitle()
                    role = Role.Tab
                    onClick { if (!chosen) onSelect(item); true }
                    if (setIcon != null && (categories.size > 1 || item.kind == Kind.CUSTOM)) onLongClick { picker = item.id; true }
                }, contentAlignment = Alignment.Center) {
                    // Keep the selection in the same translated layer even when a neighbour pushes it aside.
                    if (!glass && moving >= 0 && chosen) {
                        Box(Modifier.matchParentSize().padding(vertical = 3.dp).background(TabBlack, CircleShape))
                    }
                    Box(Modifier.graphicsLayer {
                        scaleX = if (moving == i) 1.18f else 1f
                        scaleY = scaleX
                    }) {
                        CategoryMark(item.icon, { active }, 26.dp) { motion.value }
                    }
                    if (setIcon != null) {
                        DropdownMenu(picker == item.id, { picker = null; tour?.advance(2,3) }, shape = Tile, containerColor = Sheet) {
                            if (categories.size > 1 && tour == null) {
                                Box(Modifier.align(Alignment.CenterHorizontally)) {
                                    TrashButton(tr("Delete")) { picker=null; confirm=item }
                                }
                            }
                            if (item.kind == Kind.CUSTOM) (listOf(CategoryIcon.PRISM, CategoryIcon.STEPS, CategoryIcon.CROSS) + CategoryIcon.entries.drop(3).take(5)).chunked(4).forEach { group ->
                                Row(Modifier.padding(horizontal = 6.dp)) {
                                    group.forEach { icon ->
                                        Box(Modifier.size(50.dp).padding(2.dp).clip(Tile)
                                            .background(if (icon == item.icon) (if (glass) Signal.copy(.12f) else TabBlack) else Paper)
                                            .semantics { contentDescription = tr(icon.label) }
                                            .clickable { tick(); picker = null; setIcon(item.id,icon); tour?.advance(2,3) },
                                            contentAlignment = Alignment.Center) {
                                            CategoryMark(icon, { if (icon == item.icon) 1f else 0f }, accent = true)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (glass && !overcast && !glass2) {
            Box(Modifier.offset { IntOffset((step.toPx() * lensPosition()).roundToInt(), 0) }
                .width(step).fillMaxHeight().padding(horizontal = 1.dp, vertical = 1.dp)
                .glassPane(CircleShape, tint = Signal, strength = if (night) .14f else .085f))
        }
        if (plus) Box(Modifier.align(Alignment.CenterEnd).width(step).fillMaxHeight()
            .clickable { tick(); adding=true }.semantics { contentDescription=tr("Add category") },
            contentAlignment=Alignment.Center) {
            Text("+",color=Signal,fontSize=30.sp)
            DropdownMenu(adding,{adding=false},shape=Tile,containerColor=Sheet) {
                val choices = archived.sortedBy { it.kind.ordinal }
                choices.forEach { tab -> key(tab.id) {
                    if (tab.kind == Kind.CUSTOM) {
                        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).combinedClickable(
                            onClick={adding=false; addTab?.invoke(tab.id)},
                            onLongClickLabel=tr("Delete permanently"),
                            onLongClick={tick(); permanent=tab}
                        ).padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
                            CategoryMark(tab.icon,{0f},accent=true)
                            Text(tab.displayTitle(),Modifier.padding(start=12.dp))
                        }
                    } else DropdownMenuItem(text={Text(tab.displayTitle())},leadingIcon={CategoryMark(tab.icon,{0f},accent=true)},
                        onClick={adding=false;addTab?.invoke(tab.id)})
                } }
                DropdownMenuItem(text={Text(tr("New custom list"))},leadingIcon={Text("+",color=Signal,fontSize=24.sp)},
                    onClick={adding=false;addTab?.invoke(null)})
            }
        }
    }
}
