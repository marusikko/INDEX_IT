package dev.folio.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import dev.folio.data.*

import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun StageMenu(stage: Stage, select: (Stage) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val tick = rememberTick()
    Box {
        Row(Modifier.heightIn(min = 44.dp).clip(Tile)
            .clickable(role = Role.Button, onClickLabel = tr("Change status")) { expanded = true }
            .padding(start = 6.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            StageMark(stage, 15.dp)
            AnimatedContent(stage, label = tr("Status"), modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(tr(it.label), style = Mono, color = Ink)
            }
            Canvas(Modifier.size(9.dp)) {
                val y = size.height * .3f
                drawLine(Ink, Offset(0f,y), Offset(center.x, size.height-y), 1.5.dp.toPx())
                drawLine(Ink, Offset(center.x, size.height-y), Offset(size.width,y), 1.5.dp.toPx())
            }
        }
        DropdownMenu(expanded, { expanded = false }, shape = Tile, containerColor = Sheet) {
            Stage.entries.forEach { option ->
                DropdownMenuItem(text = { Text(tr(option.label), color = if (option == stage) Signal else Ink) },
                    leadingIcon = { StageMark(option, 16.dp) },
                    modifier = Modifier.semantics { selected = option == stage }, onClick = {
                        expanded = false
                        if (option != stage) {
                            tick()
                            select(option)
                        }
                    })
            }
        }
    }
}

@Composable
fun Description(entry: Entry, update: (String, Boolean) -> Unit) {
    val focus = LocalFocusManager.current
    var draft by rememberSaveable(entry.id) { mutableStateOf(entry.description) }
    var focused by remember { mutableStateOf(false) }
    val stored by rememberUpdatedState(entry.description)
    // Back can dispose a focused editor before its scheduled write has run.
    DisposableEffect(entry.id) {
        onDispose { if (focused && draft != stored) update(draft, true) }
    }
    val empty = draft.isEmpty()
    val style = MaterialTheme.typography.bodyLarge.copy(color = Ink, lineHeight = 24.sp)
    BasicTextField(
        value = draft,
        onValueChange = {
            if (it.length <= 20_000) {
                draft = it
                update(draft, false)
            }
        },
        textStyle = style,
        cursorBrush = SolidColor(Signal),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default),
        modifier = Modifier.fillMaxWidth().onFocusChanged {
            if (focused && !it.isFocused && draft != entry.description) update(draft, true)
            focused = it.isFocused
        }.semantics { contentDescription = tr("Description") },
        decorationBox = { input ->
            Box(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .then(if (empty) Modifier.border(1.dp, Color(0xffdedee1), Tile) else Modifier)
                .padding(horizontal = if (empty) 14.dp else 0.dp, vertical = 12.dp)) {
                if (empty) NotePrompt(entry.kind)
                input()
            }
        }
    )
    if (focused && draft.length >= 19_500) Text("${draft.length} / 20000", style = Mono, color = Muted)
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun Rating(score: Int?, onChange: (Int?) -> Unit) {
    val tick = rememberTick()
    val target = (score ?: 0) * 4f
    // One cursor for all 40 pixels. A second tap reverses from the current frame.
    val cursor = remember { Animatable(target) }
    LaunchedEffect(target) {
        val distance = abs(target - cursor.value)
        if (distance > 0f) {
            cursor.animateTo(target, tween(100 + (distance * 17).roundToInt(), easing = LinearEasing))
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(tr("Your rating"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        Row(Modifier.heightIn(min = 44.dp).combinedClickable(
            enabled = score != null,
            interactionSource = remember { MutableInteractionSource() }, indication = null,
            onLongClick = { tick(); onChange(null) }, onClick = {}
        ), verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(score ?: 0, transitionSpec = {
                val sign = if (targetState > initialState) 1 else -1
                (fadeIn(tween(140)) + slideInVertically(tween(180)) { it * sign }) togetherWith
                    (fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it * sign })
            }, label = "Rating digits") { value ->
                if (value == 0) Text("—", color = Muted, fontSize = 20.sp) else Counter(value)
            }
            Text(" / 10", style = Mono, color = Muted)
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp).selectableGroup()) {
        for (value in 1..10) {
            Box(Modifier.weight(1f).heightIn(min = 48.dp)
                .semantics { contentDescription = "$value out of 10" }
                .selectable(selected = score == value, role = Role.RadioButton,
                    interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    if (score != value) {
                        tick()
                        onChange(value)
                    }
                }, contentAlignment = Alignment.Center) {
                Canvas(Modifier.padding(horizontal = 2.dp).aspectRatio(1f).clip(RoundedCornerShape(3.dp))) {
                    val filled = (cursor.value.roundToInt() - 4 * (value - 1)).coerceIn(0, 4)
                    if (filled == 4) {
                        drawRect(Signal)
                    } else {
                        val width = 1.5.dp.toPx()
                        drawRoundRect(Color(0xffaaaab0), Offset(width / 2, width / 2),
                            Size(size.width - width, size.height - width), CornerRadius(2.25.dp.toPx()),
                            style = Stroke(width))
                        // Left column first, then right. Erasing follows the exact reverse order.
                        repeat(filled) { i ->
                            drawRect(Signal, Offset(i / 2 * center.x, i % 2 * center.y), Size(center.x, center.y))
                        }
                    }
                }
            }
        }
    }
}
