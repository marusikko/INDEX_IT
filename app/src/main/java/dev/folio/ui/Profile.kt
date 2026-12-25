package dev.folio.ui

import androidx.lifecycle.repeatOnLifecycle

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

import android.content.Context
import android.net.Uri
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import java.time.LocalDate

val LocalTicksEnabled = compositionLocalOf { true }

@Composable
fun rememberTick(): () -> Unit {
    val view = LocalView.current
    val enabled by rememberUpdatedState(LocalTicksEnabled.current)
    return remember(view) {
        { if (enabled) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
          Unit }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProfilePanel(
    visible: Boolean, dismiss: () -> Unit, count: Int, haptics: Boolean,
    theme: Appearance, chooseTheme: (Appearance) -> Unit,
    setHaptics: (Boolean) -> Unit, busy: Boolean, export: (Uri) -> Unit, restore: (Uri) -> Unit, tutorial: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("profile", Context.MODE_PRIVATE) }
    val frosted = glass
    val rotation = remember { Animatable(0f) }
    val checkScope = rememberCoroutineScope()
    var manualCheck by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(context) {
        (context as? androidx.lifecycle.LifecycleOwner)?.lifecycle?.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                update = Updates.check(context.applicationContext)
                kotlinx.coroutines.delay(86_400_000L)
            }
        } ?: run { update = Updates.check(context.applicationContext) }
    }
    if (manualCheck) UpdateDialog({manualCheck=false}) { update=it }
    var name by remember { mutableStateOf(prefs.getString("name", null) ?: "My library") }
    val pickPhoto = rememberPhotoPicker()
    val avatar = avatarModel()
    var confirmRemoval by rememberSaveable { mutableStateOf(false) }
    if (confirmRemoval && visible && avatar.photo != null) {
        AlertDialog(onDismissRequest = { confirmRemoval = false }, containerColor = Sheet,
            title = { Text(tr("Remove profile photo?")) },
            text = { Text(tr("The default avatar will be restored.")) },
            confirmButton = { TextButton(onClick = {
                confirmRemoval = false
                avatar.reset()
            }) { Text(tr("Delete"), color = Signal) } },
            dismissButton = { TextButton(onClick = { confirmRemoval = false }) { Text(tr("Cancel")) } })
    }
    var support by rememberSaveable { mutableStateOf(false) }
    if (support) SupportDialog { support = false }
    val links = LocalUriHandler.current
    var showLanguages by rememberSaveable { mutableStateOf(false) }
    if (showLanguages) AlertDialog(onDismissRequest = { showLanguages = false }, containerColor = Sheet,
        title = { Text(tr("Language")) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for ((code, label) in languages) {
                    Row(Modifier.fillMaxWidth().clickable {
                        language = code
                        prefs.edit().putString("language", code).apply()
                        showLanguages = false
                    }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(code == language, onClick = null, modifier = Modifier.padding(14.dp))
                        Text(label)
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { showLanguages = false }) { Text(tr("Cancel")) } })
    var editing by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<Uri?>(null) }
    val save = rememberLauncherForActivityResult(CreateDocument("application/zip")) { it?.let(export) }
    val pick = rememberLauncherForActivityResult(OpenDocument()) { pending = it }
    BackHandler(visible) { dismiss() }
    AnimatedVisibility(visible, enter = fadeIn(tween(180)), exit = fadeOut(tween(220))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (frosted) .23f else .42f))
            .clickable(remember { MutableInteractionSource() }, indication = null,
                onClickLabel = tr("Close profile"), onClick = dismiss))
    }
    AnimatedVisibility(visible, enter = slideInVertically(tween(320)) { -it },
        exit = slideOutVertically(tween(240)) { -it }) {
        val density = LocalDensity.current
        val threshold = with(density) { 78.dp.toPx() }
        val scroll = rememberScrollState()
        var travel by remember { mutableFloatStateOf(0f) }
        var height by remember { mutableIntStateOf(1) }
        val scope = rememberCoroutineScope()
        var returning by remember { mutableStateOf<Job?>(null) }
        val drag = rememberDraggableState { delta ->
            travel = (travel + delta).coerceIn(-height.toFloat(),threshold * 4)
        }
        val gesture = Modifier.draggable(drag, Orientation.Vertical,
            onDragStarted = { returning?.cancel() },
            onDragStopped = { velocity ->
                val close = travel < -threshold || (travel < -threshold*.3f && velocity < -threshold*9)
                val rebound = travel > threshold*1.65f
                if (close) dismiss()
                else returning = scope.launch {
                    var released = false
                    animate(travel, 0f, animationSpec = spring(dampingRatio = .64f, stiffness = 370f)) { value,_ ->
                        travel = value
                        if (rebound && !released && value < threshold*.1f) {
                            released = true
                            dismiss()
                        }
                    }
                }
            })
        Box(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.TopCenter) {
            val panel = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth()
                .onSizeChanged { height = it.height }
                .graphicsLayer {
                    translationY = travel.coerceAtMost(0f)
                    transformOrigin = TransformOrigin(.5f,0f)
                    val pull = travel.coerceAtLeast(0f)
                    scaleY = 1 + pull / (1 + pull / threshold) / height
                }
                .then(gesture)
                .clip(panel)
                .then(if (frosted) Modifier.glassPane(panel, Paper, .84f) else Modifier.background(Paper))
                .semantics { paneTitle = tr("Profile and settings") }
                .pointerInput(Unit) { detectTapGestures { } }
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .verticalScroll(scroll, enabled = scroll.maxValue > 0).padding(horizontal = 22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("PROFILE"), Modifier.weight(1f), color = Signal, style = Mono, letterSpacing = 3.sp)
                    Tool(Symbol.CLOSE, tr("Close profile"), action = dismiss)
                }
                Row(Modifier.fillMaxWidth().clip(Tile).clickable(onClickLabel = tr("Edit profile name")) {
                    editing = true
                }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(62.dp).combinedClickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                        enabled = !avatar.saving, role = Role.Button,
                        onLongClickLabel = tr("Remove profile photo?"),
                        onLongClick = if (avatar.photo != null) ({ confirmRemoval = true }) else null,
                        onClickLabel = tr("Choose profile photo"), onClick = pickPhoto)) {
                        Avatar(Modifier.fillMaxSize())
                    }
                    Column(Modifier.padding(horizontal = 16.dp).weight(1f)) {
                        Text(if (prefs.contains("name")) name else tr(name), fontSize = 25.sp, fontWeight = FontWeight.Medium,
                            letterSpacing = (-.7).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(tr("On device") + " · $count",
                            color = Muted, fontSize = 14.sp)
                    }
                    ProfileIcon(MenuIcon.EDIT)
                }
                Spacer(Modifier.height(12.dp))
                val group = RoundedCornerShape(22.dp)
                Column(Modifier.clip(group).then(if (frosted) Modifier
                    .border(1.dp, Color.White.copy(if (night) .19f else .65f), group)
                    .background(Ink.copy(.055f)) else Modifier),
                    verticalArrangement = Arrangement.spacedBy(if (frosted) 1.dp else 2.dp)) {
                    val row = Modifier.fillMaxWidth().background(if (frosted) Sheet.copy(.50f) else Sheet)
                    Row(row.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Appearance.entries.forEach { option ->
                            val active = option == theme
                            val shape = if (frosted) CircleShape else Tile
                            Box(Modifier.weight(1f).height(39.dp).clip(shape)
                                .then(when {
                                    !frosted -> Modifier.background(if (active) Ink else Paper)
                                    active -> Modifier.glassPane(shape, Ink, .90f)
                                    else -> Modifier.background(Paper.copy(.35f))
                                })
                                .clickable { chooseTheme(option) }, contentAlignment = Alignment.Center) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    val tint = if (active) Sheet else Ink
                                    Canvas(Modifier.size(15.dp)) {
                                        val r = size.width/2
                                        when (option) {
                                            Appearance.Day -> {
                                                drawCircle(tint,r*.48f)
                                                repeat(8) { rotate(it*45f) {
                                                    drawLine(tint,Offset(r,0f),Offset(r,r*.29f),1.4.dp.toPx())
                                                } }
                                            }
                                            Appearance.System -> {
                                                drawCircle(tint,r*.88f,style=Stroke(1.3.dp.toPx()))
                                                drawArc(tint,90f,180f,true)
                                            }
                                            Appearance.Dark -> {
                                                drawCircle(tint,r*.94f)
                                                drawCircle(if (active) Ink else Paper,r*.8f,Offset(r*1.5f,r*.6f))
                                            }
                                        }
                                    }
                                    Text(tr(option.name), color = tint, style = Mono, fontSize = 11.sp,maxLines=1)
                                }
                            }
                        }
                    }
                    ProfileSwitch(row, MenuIcon.TICKS, tr("Haptic feedback"), haptics, setHaptics)
                    ThemePicker(Modifier.fillMaxWidth(), prefs::chooseInterfaceTheme)
                    Row(row.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                        val half = Modifier.weight(1f).fillMaxHeight()
                        ProfileAction(half, MenuIcon.EXPORT, tr("Export"), !busy) {
                            save.launch("Library-${LocalDate.now()}.zip")
                        }
                        VerticalDivider(Modifier.fillMaxHeight().padding(vertical = 10.dp), color = Muted.copy(.25f))
                        ProfileAction(half, MenuIcon.IMPORT, tr("Import ZIP"), !busy) {
                            pick.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                        }
                    }
                    val safety = java.io.File(context.filesDir,"before-sync.zip")
                    if (!busy && safety.isFile) ProfileAction(row, MenuIcon.IMPORT, tr("Before sync"), true) {
                        pending = Uri.fromFile(safety)
                    }
                    ProfileAction(row, MenuIcon.LANGUAGE, tr("Language"), true) { showLanguages = true }
                    Row(row.clickable {
                        try { links.openUri("https://github.com/marusikko/INDEX_IT/releases") }
                        catch (_: IllegalArgumentException) { android.widget.Toast.makeText(context,tr("Could not open link"),0).show() }
                    }.heightIn(min = 50.dp).padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text("↗", color = Signal, fontSize = 21.sp)
                        Column(Modifier.weight(1f).padding(start=14.dp)) {
                            Text(tr("GitHub releases").replace(" GitHub","\nGitHub").replace("GitHub ","GitHub\n").replace("GitHub-","GitHub\n"), lineHeight=19.sp)
                            update?.let { Text(tr("Update available")+" "+it, color=Signal, fontSize=12.sp) }
                        }
                        Text("v" + dev.folio.BuildConfig.VERSION_NAME, style=Mono, color=Muted)
                        IconButton(enabled = !manualCheck && !rotation.isRunning, onClick = {
                            checkScope.launch {
                                rotation.snapTo(0f)
                                rotation.animateTo(1080f, tween(950, easing = FastOutSlowInEasing))
                                manualCheck = true
                            }
                        }, modifier = Modifier.semantics { contentDescription = tr("Check updates") }) {
                            Canvas(Modifier.size(24.dp).graphicsLayer { rotationZ = rotation.value }) {
                                val r = size.width / 2
                                val w = 2.dp.toPx()
                                drawArc(Signal,0f,300f,false,Offset(r*.25f,r*.25f),Size(r*1.5f,r*1.5f),style=Stroke(w))
                                drawPath(Path().apply {
                                    moveTo(r*1.68f,r*.55f)
                                    lineTo(r*1.02f,r*.61f)
                                    lineTo(r*1.42f,-r*.01f)
                                    close()
                                },Signal)
                            }
                        }
                    }
                    Row(row.clickable { dismiss(); tutorial() }.heightIn(min = 50.dp).padding(horizontal=16.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Text("▷",color=Signal,fontSize=21.sp)
                        Text(tr("Replay tutorial"),Modifier.padding(start=14.dp))
                    }
                }
                val glow by rememberInfiniteTransition(label = "Signature").animateFloat(
                    0f,1f,infiniteRepeatable(tween(2200), RepeatMode.Reverse),label = "Credit")
                val signature = Mono.copy(brush = Brush.horizontalGradient(listOf(
                    lerp(Ink,Signal,glow),lerp(Signal,Ink,glow),lerp(Ink,Signal,glow))))
                Box(Modifier.align(Alignment.CenterHorizontally).clip(Tile)
                    .clickable(role = Role.Button) { support = true }
                    .heightIn(min = 40.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    Text(tr("Support author"), style = signature)
                }
                Row(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 12.dp)) {
                    Text("made by ", style = Mono, color = Muted)
                    Text("marusikko", style = signature)
                }
                Spacer(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 14.dp)
                    .size(42.dp, 4.dp).background(Color(0xffc4c4c6), CircleShape))
            }
        }
    }
    if (editing) {
        var draft by rememberSaveable { mutableStateOf(name) }
        AlertDialog(onDismissRequest = { editing = false }, containerColor = Sheet,
            title = { Text(tr("Profile name")) },
            text = { OutlinedTextField(draft, { draft = it.take(40) }, singleLine = true, shape = Tile) },
            confirmButton = { Button(enabled = draft.isNotBlank(), shape = Tile, onClick = {
                name = draft.trim()
                prefs.edit().putString("name", name).apply()
                editing = false
            }) { Text(tr("Save")) } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text(tr("Cancel"), color = Ink) } })
    }
    pending?.let { uri ->
        AlertDialog(onDismissRequest = { pending = null }, containerColor = Sheet,
            title = { Text(tr("Import library?")) },
            text = { Text(tr("Matching entries and covers will be replaced by the versions in this backup. Other entries will stay in your library.")) },
            confirmButton = { Button(enabled = !busy, shape = Tile, onClick = {
                pending = null
                restore(uri)
            }) { Text(tr("Import")) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(tr("Cancel"), color = Ink) } })
    }
}

@Composable
private fun ThemePicker(modifier: Modifier, choose: (InterfaceTheme) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val tick = rememberTick()
    val current = interfaceTheme
    Box(modifier) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = true }
            .heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            ThemeMark(current)
            Text(tr("Themes"), Modifier.padding(start = 12.dp, end = 6.dp), fontWeight = FontWeight.Medium)
            Text(tr(current.label), Modifier.weight(1f).padding(horizontal = 6.dp), fontSize = 14.sp,
                lineHeight = 17.sp, color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.End)
            val angle = animateFloatAsState(if (expanded) 180f else 0f, tween(180), label = "Theme menu")
            Canvas(Modifier.size(15.dp).graphicsLayer { rotationZ = angle.value }) {
                val d = size.width / 15
                drawLine(Muted, Offset(2*d,5*d), Offset(7.5f*d,10*d), 1.6f*d, StrokeCap.Round)
                drawLine(Muted, Offset(7.5f*d,10*d), Offset(13*d,5*d), 1.6f*d, StrokeCap.Round)
            }
        }
        DropdownMenu(expanded, { expanded = false }, modifier = Modifier.width(248.dp).selectableGroup(),
            shape = RoundedCornerShape(22.dp), containerColor = Sheet) {
            InterfaceTheme.entries.forEach { option ->
                val selected = current == option
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(Tile)
                    .background(if (selected) Signal.copy(.09f) else Color.Transparent)
                    .selectable(selected, role = Role.RadioButton) {
                        if (!selected) {
                            tick()
                            choose(option)
                        }
                        expanded = false
                    }
                    .heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    ThemeMark(option)
                    Text(tr(option.label), Modifier.weight(1f).padding(horizontal = 12.dp),
                        color = Ink, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                    if (selected) Canvas(Modifier.size(18.dp)) {
                        val d = size.width / 18
                        drawLine(Signal, Offset(2*d,9*d), Offset(7*d,14*d), 2.3f*d, StrokeCap.Round)
                        drawLine(Signal, Offset(7*d,14*d), Offset(16*d,4*d), 2.3f*d, StrokeCap.Round)
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeMark(theme: InterfaceTheme) {
    Canvas(Modifier.size(22.dp)) {
        val d = size.width / 22
        when (theme) {
            InterfaceTheme.BLOCKS -> repeat(4) { i ->
                drawRect(if (i == 0) Signal else Ink, Offset((1 + i % 2 * 11)*d, (1 + i / 2 * 11)*d),
                    Size(9*d, 9*d))
            }
            InterfaceTheme.DOTS -> repeat(9) { i ->
                drawCircle(if (i == 4) Signal else Ink, (if (i == 4) 2.8f else 1.8f)*d,
                    Offset((4 + i % 3 * 7)*d, (4 + i / 3 * 7)*d))
            }
            InterfaceTheme.OVERCAST -> {
                drawCircle(Ink, 6*d, Offset(8*d,10*d))
                drawCircle(Ink, 7*d, Offset(15*d,9*d))
                drawRoundRect(Signal, Offset(2*d,11*d), Size(19*d,8*d), CornerRadius(4*d))
            }
            InterfaceTheme.GLASS2 -> {
                drawCircle(Color(0xff007aff), 8*d, Offset(10*d, 11*d))
                drawCircle(Sheet.copy(.6f), 7*d, Offset(14*d, 13*d))
                drawCircle(Ink, 7*d, Offset(14*d, 13*d),style=Stroke(d))
                drawArc(Color.White,195f,85f,false,Offset(9*d,8*d),Size(10*d,10*d),style=Stroke(1.6f*d))
            }
        }
    }
}

private enum class MenuIcon { EDIT, TICKS, EXPORT, IMPORT, LANGUAGE, SYNC }

@Composable
private fun ProfileSwitch(
    modifier: Modifier, icon: MenuIcon, label: String, checked: Boolean, onChange: (Boolean) -> Unit
) {
    Row(modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange)
        .padding(horizontal = 16.dp).heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
        ProfileIcon(icon)
        Text(label, Modifier.padding(horizontal = 12.dp).weight(1f), fontWeight = FontWeight.Medium)
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun ProfileAction(modifier: Modifier, icon: MenuIcon, label: String, enabled: Boolean, action: () -> Unit) {
    Row(modifier.clickable(enabled = enabled, role = Role.Button, onClick = action)
        .heightIn(min = 50.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        ProfileIcon(icon)
        Text(label, Modifier.padding(start = 12.dp), fontWeight = FontWeight.Medium, color = if (enabled) Ink else Muted)
    }
}

@Composable
private fun ProfileIcon(icon: MenuIcon) {
    Canvas(Modifier.size(22.dp)) {
        val d = size.width / 22
        fun line(x: Int, y: Int, x2: Int, y2: Int) =
            drawLine(Ink, Offset(x*d,y*d), Offset(x2*d,y2*d), 2*d, StrokeCap.Square)
        when (icon) {
            MenuIcon.LANGUAGE -> {
                drawCircle(Ink,10*d,style=Stroke(1.6f*d))
                drawOval(Ink,Offset(6*d,d),Size(10*d,20*d),style=Stroke(1.5f*d))
                line(2,11,20,11)
            }
            MenuIcon.SYNC -> {
                drawArc(Ink,145f,125f,false,Offset(2*d,2*d),Size(18*d,18*d),style=Stroke(2*d))
                drawArc(Ink,-35f,125f,false,Offset(2*d,2*d),Size(18*d,18*d),style=Stroke(2*d))
                line(8,0,11,2); line(11,2,9,5)
                line(14,22,11,20); line(11,20,13,17)
            }
            MenuIcon.EDIT -> {
                line(5,15,16,4)
                line(7,17,18,6)
                line(4,18,6,18)
            }
            MenuIcon.TICKS -> {
                line(2,9,2,13)
                line(6,6,6,16)
                line(11,3,11,19)
                line(16,6,16,16)
                line(20,9,20,13)
            }
            else -> {
                val y = if (icon == MenuIcon.EXPORT) 3 else 14
                val step = if (icon == MenuIcon.EXPORT) 5 else -5
                line(11,3,11,14)
                line(6,y+step,11,y)
                line(16,y+step,11,y)
                line(3,16,3,19)
                line(3,19,19,19)
                line(19,19,19,16)
            }
        }
    }
}


