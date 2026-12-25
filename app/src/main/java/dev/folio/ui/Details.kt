package dev.folio.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import android.content.ActivityNotFoundException
import dev.folio.data.CoverChoice
import dev.folio.data.Catalog
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import dev.folio.data.platformName
import dev.folio.data.Entry
import dev.folio.data.Category
import dev.folio.data.Kind
import dev.folio.data.Stage
import dev.folio.data.CatalogItem
import androidx.compose.ui.text.style.TextOverflow

@Composable
internal fun rememberPickCover(onPicked: (android.net.Uri) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) onPicked(uri)
    }
    return {
        try {
            launcher.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, tr("No image picker available"), Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
fun Details(
    entry: Entry,
    categoryName: String,
    back: () -> Unit,
    rate: (Int?) -> Unit,
    paint: () -> Unit,
    delete: () -> Unit,
    edit: () -> Unit,
    stage: (Stage) -> Unit,
    history: (String, Boolean) -> Unit,
    describe: (String, Boolean) -> Unit
) {
    var swipe by remember { mutableFloatStateOf(1f) }
    val tilt = rememberTilt()
    val globalArt = LocalArtwork.current
    var drawn by rememberSaveable(entry.id) { mutableStateOf(globalArt) }
    var lastDrawing by rememberSaveable(entry.id) { mutableStateOf(entry.drawingPath) }
    LaunchedEffect(entry.drawingPath) {
        if (lastDrawing != entry.drawingPath) drawn = entry.drawingPath != null
        lastDrawing = entry.drawingPath
    }
    val tick = rememberTick()
    var confirming by rememberSaveable(entry.id) { mutableStateOf(false) }
    if (confirming) {
        ConfirmDelete(entry, dismiss = { confirming = false }, remove = {
            confirming = false
            delete()
        })
    }
    Surface(Modifier.fillMaxSize()) {
        if (glass) GlassEntryLight(if (drawn) entry.drawingPath else entry.coverPath)
        BoxWithConstraints(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            val wide = maxWidth >= 660.dp
            val posterWidth = (maxHeight * (if (wide) .44f else .31f)).coerceIn(124.dp, 250.dp)
            val artwork: @Composable () -> Unit = {
                CoverPaper(tilt) {
                    Box(Modifier.padding(vertical = 14.dp).width(posterWidth).tilted(tilt)) {
                        CompositionLocalProvider(LocalArtwork provides drawn) {
                            Box(Modifier.pointerInput(entry.id) {
                                var dx = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { dx = 0f },
                                    onDragEnd = { if (abs(dx) > 28.dp.toPx()) { tick(); swipe = if ((dx > 0) != drawn) 1f else -1f; drawn = !drawn } }
                                ) { change, amount -> change.consume(); dx += amount }
                            }) { MovingPoster(entry, direction = swipe, detail = true) }
                        }
                    }

                }
            }
            Column(Modifier.widthIn(max = if (wide) 960.dp else 520.dp).fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)
                    .then(if (glass) Modifier.glassPane(CircleShape, strength = .66f) else Modifier),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back, modifier = Modifier.semantics {
                        contentDescription = tr("Back to library")
                    }) {
                        Canvas(Modifier.size(22.dp)) {
                            val d = size.width / 22
                            drawLine(Ink, Offset(3*d, 11*d), Offset(20*d, 11*d), 2*d, StrokeCap.Square)
                            drawLine(Ink, Offset(3*d, 11*d), Offset(10*d, 4*d), 2*d, StrokeCap.Square)
                            drawLine(Ink, Offset(3*d, 11*d), Offset(10*d, 18*d), 2*d, StrokeCap.Square)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(categoryName.uppercase(), style = Mono, color = Muted,
                        modifier = Modifier.widthIn(max = this@BoxWithConstraints.maxWidth * .31f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.guide(10)) { Tool(Symbol.BRUSH, tr("Draw cover"), action = paint) }
                    Tool(Symbol.EDIT, tr("Edit entry"), action = edit)
                    TrashButton(tr("Delete entry")) { confirming = true }
                }
                val body = Modifier.verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, bottom = 32.dp, top = if (glass) 8.dp else 0.dp)
                val notes = if (glass) Modifier.glassPane(RoundedCornerShape(28.dp), strength = .73f)
                    .padding(16.dp) else Modifier
                if (wide) {
                    Row(body, horizontalArrangement = Arrangement.spacedBy(32.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(.85f)) { artwork() }
                        Column(Modifier.weight(1.15f).then(notes)) { EntryInfo(entry, rate, stage, history, describe) }
                    }
                } else {
                    Column(body, verticalArrangement = Arrangement.spacedBy(if (glass) 14.dp else 24.dp)) {
                        artwork()
                        Column(notes) { EntryInfo(entry, rate, stage, history, describe) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverPaper(
    coverTilt: State<Offset>? = null,
    action: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    if (glass) {
        val shape = RoundedCornerShape(if (coverTilt != null) 28.dp else 22.dp)
        Box(Modifier.fillMaxWidth().glassPane(shape, strength = if (coverTilt != null) .25f else .52f)
            .clip(shape).then(action).padding(12.dp), contentAlignment = Alignment.Center, content = content)
        return
    }
    val base = Modifier.fillMaxWidth().clip(Tile)
    if (!rememberLiquidEnabled()) {
        Box(base.dotPaper().then(action).padding(12.dp), contentAlignment = Alignment.Center, content = content)
        return
    }
    // The details screen already tracks orientation for its 3D cover.
    val lean = if (coverTilt == null) rememberLiquidTilt() else remember(coverTilt) {
        derivedStateOf { coverTilt.value / 10f }
    }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    val motion = with(LocalDensity.current) {
        rememberLiquidMotion(bounds.width.toDp(), bounds.height.toDp(), lean)
    }
    Box(base.background(Paper).onSizeChanged { bounds = it }.liquidInput(motion)) {
        LiquidBackdrop(motion, Modifier.matchParentSize())
        Box(Modifier.fillMaxWidth().then(action).padding(12.dp), contentAlignment = Alignment.Center, content = content)
    }
}

private fun Modifier.dotPaper() = background(Paper).drawBehind {
    val step = 14.dp.toPx()
    val dot = 1.5.dp.toPx()
    for (row in 0 until (size.height / step).toInt()) {
        for (col in 0 until (size.width / step).toInt()) {
            drawRect(Muted.copy(alpha = .26f), Offset((col + .5f)*step, (row + .5f)*step), Size(dot, dot))
        }
    }
}

@Composable
private fun EntryInfo(
    entry: Entry, rate: (Int?) -> Unit, stage: (Stage) -> Unit,
    history: (String, Boolean) -> Unit,
    describe: (String, Boolean) -> Unit
) {
    val detail = when (entry.kind) {
        Kind.GAME -> entry.platform
        Kind.MOVIE -> entry.minutes?.let { "$it " + tr("min") }
        Kind.BOOK -> entry.author
        Kind.CUSTOM -> null
    }
    Text(entry.title, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-1.3).sp,
        fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = if (glass) Modifier.padding(vertical = 9.dp) else Modifier,
        horizontalArrangement = Arrangement.spacedBy(if (glass) 10.dp else 0.dp)) {
        StageMenu(entry.stage, stage)
        Text(listOfNotNull(entry.year.takeIf { it > 0 }?.toString(), detail).joinToString("  ·  "),
            style = Mono, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    val credits = listOfNotNull(entry.creator, entry.genres).joinToString("  ·  ")
    if (credits.isNotEmpty()) Text(credits, fontSize = 14.sp, color = Muted)
    Spacer(Modifier.height(12.dp))
    HorizontalDivider(color = if (glass) Ink.copy(.12f) else Paper, thickness = if (glass) 1.dp else 2.dp)
    Spacer(Modifier.height(20.dp))
    Rating(entry.rating, rate)
    Spacer(Modifier.height(16.dp))
    entry.finishedOn?.let { Text(localDateLabel(it), color=Muted,style=Mono) }
    Description(entry, describe)
    HistoryNotes(entry,history)
}

@Composable
fun CreateEntry(
    initialCategory: String,
    categories: List<Category>,
    saving: Boolean,
    back: () -> Unit,
    save: (Entry, CoverChoice?) -> Unit,
    existing: List<Entry>,
    original: Entry? = null
) {
    val training = LocalGuide.current
    var categoryId by rememberSaveable { mutableStateOf(initialCategory) }
    val category = categories.firstOrNull { it.id == categoryId } ?: categories.first()
    val kind = original?.kind ?: category.kind
    val tick = rememberTick()
    var title by rememberSaveable { mutableStateOf(if(training!=null) "Titanic" else original?.title.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(original?.description.orEmpty()) }
    var date by rememberSaveable { mutableStateOf(if (original == null) java.time.LocalDate.now().toString() else original.finishedOn) }
    var year by rememberSaveable { mutableStateOf(if(training!=null) "1997" else original?.year?.takeIf { it > 0 }?.toString().orEmpty()) }
    var platform by rememberSaveable { mutableStateOf(original?.platform.orEmpty()) }
    var minutes by rememberSaveable { mutableStateOf(original?.minutes?.toString().orEmpty()) }
    var author by rememberSaveable { mutableStateOf(original?.author.orEmpty()) }
    var stage by rememberSaveable { mutableStateOf(original?.stage ?: Stage.DONE) }
    var rating by rememberSaveable { mutableStateOf(original?.rating) }
    var cover by rememberSaveable { mutableStateOf((training?.poster ?: original?.coverPath)?.let { CoverChoice(android.net.Uri.fromFile(java.io.File(it)).toString()) }) }
    var selected by rememberSaveable { mutableStateOf<CatalogItem?>(null) }
    var suggest by rememberSaveable { mutableStateOf(false) }
    var fetching by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val pick = rememberCoverChooser(kind, title, cover) { cover = it }
    val duplicate = remember(existing, categoryId, title, year, selected) {
        existing.any {
            it.id != original?.id && it.categoryId == categoryId && ((it.catalogId != null && it.catalogId == selected?.id) ||
                (it.title.equals(title.trim(), ignoreCase = true) &&
                    (it.year == 0 || year.isBlank() || it.year == year.toIntOrNull())))
        }
    }
    fun resetSuggestion() {
        selected?.let { hit ->
            if (cover?.address == hit.image) cover = null
            if (year == hit.year?.toString()) year = ""
            if (author == hit.author) author = ""
            if (minutes == hit.minutes?.toString()) minutes = ""
            if (platform in hit.platforms) platform = ""
        }
        selected = null
    }
    fun applySuggestion(hit: CatalogItem) {
        selected = hit
        if (year.isBlank()) year = hit.year?.toString().orEmpty()
        if (author.isBlank()) author = hit.author.orEmpty()
        if (minutes.isBlank()) minutes = hit.minutes?.toString().orEmpty()
        if (platform.isBlank() && hit.platforms.size == 1) platform = hit.platforms.first()
    }
    LaunchedEffect(selected?.id, categoryId) {
        fetching = false
        val hit = selected ?: return@LaunchedEffect
        if (!hit.id.startsWith("Q") && !hit.id.startsWith("steam:")) return@LaunchedEffect
        fetching = true
        try {
            val detailed = Catalog.metadata(kind, hit)
            if (selected?.id == hit.id) applySuggestion(detailed)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Partial metadata is optional, and all form fields stay editable.
        } finally {
            fetching = false
        }
    }
    val badYear = year.isNotEmpty() && (year.toIntOrNull() ?: 0) !in 1..9999
    val badMinutes = kind == Kind.MOVIE && minutes.isNotEmpty() && (minutes.toIntOrNull() ?: 0) !in 1..999999
    val canSave = !(fetching && selected?.id?.startsWith("steam:") == true && year.isBlank()) && categoryId == category.id && !saving && title.isNotBlank() && !badYear && !badMinutes

    BackHandler(enabled = saving) {}
    Surface(Modifier.fillMaxSize(), color = if (glass) Color.Transparent else MaterialTheme.colorScheme.surface,
        contentColor = if (glass) Ink else contentColorFor(MaterialTheme.colorScheme.surface)) {
        if (glass) GlassEntryLight(original?.coverPath, editing = true)
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 540.dp).fillMaxWidth()) {
                val toolbar = if (glass) Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    .glassPane(CircleShape, strength = .71f).padding(start = 2.dp, end = 6.dp, top = 3.dp, bottom = 3.dp)
                    else Modifier.padding(start = 6.dp, end = 18.dp, top = 8.dp, bottom = 12.dp)
                Row(Modifier.fillMaxWidth().then(toolbar),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back, enabled = !saving, modifier = Modifier.semantics {
                        contentDescription = tr("Cancel")
                    }) {
                        Canvas(Modifier.size(20.dp)) {
                            drawLine(Ink, Offset.Zero, Offset(size.width, size.height), 2.dp.toPx())
                            drawLine(Ink, Offset(size.width, 0f), Offset(0f, size.height), 2.dp.toPx())
                        }
                    }
                    Text(if (original == null) tr("New entry") else tr("Edit entry"), Modifier.weight(1f).semantics { heading() },
                        fontSize = if (glass) 21.sp else 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.8).sp)
                    Button(
                        modifier = Modifier.guide(8), enabled = canSave,
                        onClick = {
                            focus.clearFocus()
                            val prior = original?.takeIf { it.kind == kind && selected == null }
                            save(Entry(
                                id = original?.id ?: 0, kind = kind, categoryId = categoryId, title = title.trim(), year = year.toIntOrNull() ?: 0,
                                stage = stage, rating = rating, finishedOn = date, description = description,
                                catalogId = selected?.id ?: prior?.catalogId, creator = selected?.creator ?: prior?.creator, genres = selected?.genres ?: prior?.genres,
                                platform = platform.platformName().takeIf { kind == Kind.GAME && it.isNotBlank() },
                                author = author.trim().takeIf { kind == Kind.BOOK && it.isNotBlank() },
                                minutes = minutes.toIntOrNull()?.takeIf { kind == Kind.MOVIE }
                            ), cover)
                        },
                        shape = if (glass) CircleShape else Tile,
                        colors = if (glass) ButtonDefaults.buttonColors(
                            containerColor = Signal, contentColor = Color.White,
                            disabledContainerColor = Ink.copy(.09f), disabledContentColor = Ink.copy(.5f)
                        ) else ButtonDefaults.buttonColors()
                    ) {
                        if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(if (original == null) tr("Add") else tr("Save"))
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, bottom = 24.dp, top = if (glass) 6.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    CategoryRail(categories, categoryId, onSelect = {
                        focus.clearFocus()
                        tick()
                        resetSuggestion()
                        categoryId = it.id
                        suggest = title.isNotBlank()
                    })
                    EntryField(tr("Title"), title, {
                        resetSuggestion()
                        title = it
                        suggest = true
                    })
                    if (suggest && title.trim().length >= 2) {
                        Suggestions(kind, title.trim(), existing.filter { it.id != original?.id && it.categoryId == categoryId }, dismiss = { suggest = false }) { hit ->
                            focus.clearFocus()
                            suggest = false
                            title = hit.title
                            if (cover == null) cover = hit.image?.let { CoverChoice(it) }
                            applySuggestion(hit)
                        }
                    }
                    if (training == null && duplicate && original == null) Text(tr("Already in your library · Add will create another copy."),
                        modifier = if (glass) Modifier.glassPane(Tile, strength = .8f).padding(10.dp) else Modifier,
                        color = Signal, fontSize = 13.sp)
                    if (fetching) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                    CoverPaper(action = Modifier.clickable(enabled = !saving, role = Role.Button) {
                        focus.clearFocus()
                        pick()
                    }) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Crossfade(cover, Modifier.width(72.dp), label = "Cover preview") { uri ->
                                if (uri != null) CoverPreview(uri)
                                else Box(Modifier.fillMaxWidth().aspectRatio(.71f)
                                    .glassPane(Tile, strength = .66f), contentAlignment = Alignment.Center) {
                                    Canvas(Modifier.size(20.dp)) {
                                        drawLine(Signal, Offset(0f, center.y), Offset(size.width, center.y), 2.dp.toPx())
                                        drawLine(Signal, Offset(center.x, 0f), Offset(center.x, size.height), 2.dp.toPx())
                                    }
                                }
                            }
                            Text(if (cover == null) tr("Choose cover") else tr("Change cover"),
                                Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            if (cover != null) Tool(Symbol.CLOSE, tr("Remove cover")) { cover = null }
                        }
                    }

                    AnimatedContent(kind, transitionSpec = {
                        val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        (slideInHorizontally(tween(180)) { dir * it / 8 } + fadeIn(tween(140))) togetherWith
                            (slideOutHorizontally(tween(160)) { -dir * it / 8 } + fadeOut(tween(120)))
                    }, label = "Category field") { category ->
                        when (category) {
                            Kind.CUSTOM -> Unit
                            Kind.GAME -> EntryField(tr("Platform"), platform, { platform = it })
                            Kind.BOOK -> EntryField(tr("Author"), author, { author = it })
                            Kind.MOVIE -> EntryField(tr("Duration in minutes"), minutes, { minutes = it },
                                digits = 6, invalid = badMinutes)
                        }
                    }
                    val platforms = selected?.platforms.orEmpty()
                    if (kind == Kind.GAME && platforms.size > 1) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            platforms.forEach { name ->
                                val shape = if (glass) CircleShape else Tile
                                Text(name, Modifier.clip(shape).glassPane(shape, if (platform == name) Ink else Paper)
                                    .clickable { platform = name }.padding(horizontal = 12.dp, vertical = 10.dp),
                                    color = if (platform == name) Sheet else Ink, fontSize = 13.sp)
                            }
                        }
                    }
                    listOfNotNull(selected?.creator, selected?.genres).joinToString("  ·  ").takeIf { it.isNotEmpty() }
                        ?.let { Text(it, color = Muted, fontSize = 14.sp,
                            modifier = if (glass) Modifier.glassPane(Tile, strength = .8f).padding(10.dp) else Modifier) }
                    EntryField(tr("Year"), year, { year = it }, digits = 4, invalid = badYear, last = true)
                    val section = if (glass) Modifier.glassPane(RoundedCornerShape(22.dp), strength = .63f)
                        .padding(horizontal = 14.dp, vertical = 6.dp) else Modifier
                    Row(Modifier.fillMaxWidth().then(section), verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Status"), style = Mono, color = Muted, modifier = Modifier.weight(1f))
                        StageMenu(stage) { stage = it }
                    }
                    Column(if (glass) section else Modifier.padding(top = 6.dp)) { Rating(rating) { rating = it } }
                    Box(section) { CompletionDate(kind,date) { date=it } }
                    Column {
                        OutlinedTextField(description, { description = it.take(20_000) },
                            modifier = Modifier.fillMaxWidth().then(if (glass) Modifier.glassPane(
                                RoundedCornerShape(22.dp), strength = .72f) else Modifier),
                            shape = if (glass) RoundedCornerShape(22.dp) else Tile, minLines = 3, maxLines = 7,
                            colors = if (glass) glassOutlineColors() else OutlinedTextFieldDefaults.colors(),
                            placeholder = { NotePrompt(kind) },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryField(
    label: String, value: String, update: (String) -> Unit,
    digits: Int? = null, invalid: Boolean = false, last: Boolean = false
) {
    val fieldColor = if (glass) Color.Transparent else Paper
    TextField(
        value = value,
        onValueChange = { next ->
            if (digits == null) update(next.take(1024))
            else update(next.filter { it in '0'..'9' }.take(digits))
        },
        modifier = Modifier.fillMaxWidth().then(if (glass) Modifier.glassPane(RoundedCornerShape(22.dp), strength = .72f) else Modifier),
        label = { Text(label) },
        singleLine = true,
        isError = invalid,
        supportingText = if (invalid) ({ Text(tr("Enter a positive number or leave blank")) }) else null,
        keyboardOptions = KeyboardOptions(
            capitalization = if (digits == null) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
            keyboardType = if (digits == null) KeyboardType.Text else KeyboardType.Number,
            imeAction = if (last) ImeAction.Done else ImeAction.Next
        ),
        shape = if (glass) RoundedCornerShape(22.dp) else Tile,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = fieldColor, unfocusedContainerColor = fieldColor, errorContainerColor = fieldColor,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent, focusedLabelColor = Signal, unfocusedLabelColor = Muted
        )
    )
}
