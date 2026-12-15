package dev.folio.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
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
    modifier: Modifier = Modifier, setIcon: ((CategoryIcon) -> Unit)? = null
) {
    val index = categories.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    val position by animateFloatAsState(index.toFloat(), tween(460, easing = glide), label = "Floating selection")
    var picker by remember { mutableStateOf(false) }
    val tick = rememberTick()
    BoxWithConstraints(modifier.fillMaxWidth().height(58.dp).clip(CircleShape)
        .background(if (night) Color(0xff343437) else Color(0xfffafafa)).padding(5.dp)) {
        val step = maxWidth / categories.size
        Box(Modifier.offset { IntOffset((step.toPx() * position).roundToInt(),0) }
            .width(step).fillMaxHeight().padding(vertical = 3.dp)
            .background(TabBlack, CircleShape))
        Row {
            categories.forEachIndexed { i, item ->
                val chosen = index == i
                val active by animateFloatAsState(if (chosen) 1f else 0f, tween(205), label = "Icon tint")
                val motion = remember { Animatable(1f) }
                LaunchedEffect(chosen, item.icon) {
                    if (chosen) { motion.snapTo(0f); motion.animateTo(1f, tween(570, easing = LinearEasing)) }
                    else motion.snapTo(1f)
                }
                Box(Modifier.weight(1f).fillMaxHeight().semantics {
                    selected = chosen
                    contentDescription = tr(item.label)
                }.combinedClickable(interactionSource = remember { MutableInteractionSource() },
                    indication = null, role = Role.Tab,
                    onLongClick = if (setIcon != null && i == 3) ({ tick(); picker = true }) else null,
                    onClick = { if (!chosen) onSelect(item) }), contentAlignment = Alignment.Center) {
                    CategoryMark(item.icon, { active }, 26.dp) { motion.value }
                    if (i == 3 && setIcon != null) {
                        DropdownMenu(picker, { picker = false }, shape = Tile, containerColor = Sheet) {
                            CategoryIcon.entries.chunked(4).forEach { group ->
                                Row(Modifier.padding(horizontal = 6.dp)) {
                                    group.forEach { icon ->
                                        Box(Modifier.size(50.dp).padding(2.dp).clip(Tile)
                                            .background(if (icon == item.icon) TabBlack else Paper)
                                            .semantics { contentDescription = tr(icon.label) }
                                            .clickable { tick(); picker = false; setIcon(icon) },
                                            contentAlignment = Alignment.Center) {
                                            CategoryMark(icon, { if (icon == item.icon) 1f else 0f })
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
