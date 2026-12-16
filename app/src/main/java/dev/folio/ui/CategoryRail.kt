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
    modifier: Modifier = Modifier, arrange: ((List<String>) -> Unit)? = null, setIcon: ((CategoryIcon) -> Unit)? = null
) {
    val tour = LocalGuide.current
    val index = categories.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    val position by animateFloatAsState(index.toFloat(), tween(460, easing = glide), label = "Floating selection")
    var picker by remember { mutableStateOf(false) }
    val tick = rememberTick()
    var moving by remember { mutableIntStateOf(-1) }
    var delta by remember { mutableFloatStateOf(0f) }
    val select by rememberUpdatedState(onSelect)
    val reorder by rememberUpdatedState(arrange)
    val selectedTab by rememberUpdatedState(selectedId)
    val current by rememberUpdatedState(categories)
    BoxWithConstraints(modifier.fillMaxWidth().height(58.dp).clip(CircleShape)
        .background(if (night) Color(0xff343437) else Color(0xfffafafa)).padding(5.dp)) {
        val step = maxWidth / categories.size
        Box(Modifier.offset { IntOffset((step.toPx() * position).roundToInt(),0) }
            .width(step).fillMaxHeight().padding(vertical = 3.dp)
            .background(TabBlack, CircleShape))
        val stride = with(androidx.compose.ui.platform.LocalDensity.current) { step.toPx() }
        val destination = (moving + (delta / stride).roundToInt()).coerceIn(categories.indices)
        Row(Modifier.pointerInput(stride, arrange != null, tour) {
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
                        } else if (current[from].kind == Kind.CUSTOM) picker = true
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
                        scaleX = if (moving == i) 1.18f else 1f
                        scaleY = scaleX
                    }.semantics {
                    selected = chosen
                    contentDescription = item.displayTitle()
                    role = Role.Tab
                    onClick { if (!chosen) onSelect(item); true }
                    if (setIcon != null && item.kind == Kind.CUSTOM) onLongClick { picker = true; true }
                }, contentAlignment = Alignment.Center) {
                    CategoryMark(item.icon, { active }, 26.dp) { motion.value }
                    if (item.kind == Kind.CUSTOM && setIcon != null) {
                        DropdownMenu(picker, { picker = false; tour?.advance(2,3) }, shape = Tile, containerColor = Sheet) {
                            (listOf(CategoryIcon.PRISM, CategoryIcon.STEPS, CategoryIcon.CROSS) + CategoryIcon.entries.drop(3).take(5)).chunked(4).forEach { group ->
                                Row(Modifier.padding(horizontal = 6.dp)) {
                                    group.forEach { icon ->
                                        Box(Modifier.size(50.dp).padding(2.dp).clip(Tile)
                                            .background(if (icon == item.icon) TabBlack else Paper)
                                            .semantics { contentDescription = tr(icon.label) }
                                            .clickable { tick(); picker = false; setIcon(icon); tour?.advance(2,3) },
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
    }
}
