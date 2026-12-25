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

import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private enum class CoverPage { OPTIONS, SEARCH, LINK, CROP }

@Composable
fun rememberCoverChooser(kind: Kind, title: String, current: CoverChoice?, choose: (CoverChoice?) -> Unit): () -> Unit {
    var page by rememberSaveable { mutableStateOf<CoverPage?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableStateOf<CoverChoice?>(null) }
    fun preview(image: CoverChoice) {
        source = image
        page = CoverPage.CROP
    }
    val pick = rememberPickCover { preview(CoverChoice(it.toString())) }
    fun finish(value: CoverChoice?) {
        page = null
        source = null
        choose(value)
    }
    val active = page
    if (active != null) {
        GlassWindow()
        Dialog(onDismissRequest = { page = null }) {
            Surface(modifier = if (glass) Modifier.glassPane(RoundedCornerShape(24.dp), strength = .90f) else Modifier,
                shape = RoundedCornerShape(24.dp), color = if (glass) Color.Transparent else Sheet) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(when (active) {
                            CoverPage.CROP -> tr("Frame cover")
                            CoverPage.LINK -> tr("Image link")
                            CoverPage.SEARCH -> tr("Find cover")
                            CoverPage.OPTIONS -> tr("Cover")
                        }, Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Tool(Symbol.CLOSE, tr("Close")) { page = null }
                    }
                    when (active) {
                        CoverPage.OPTIONS -> {
                            if (current != null) Choice(tr("Adjust current cover")) { preview(current) }
                            Choice(tr("Find online")) { page = CoverPage.SEARCH }
                            Choice(tr("Choose from device")) { page = null; pick() }
                            Choice(tr("Paste image link")) { page = CoverPage.LINK }
                            if (current != null) Choice(tr("Remove cover"), Signal) { finish(null) }
                        }
                        CoverPage.SEARCH -> {
                            val focus = LocalFocusManager.current
                            TextField(query, { query = it.take(160) }, singleLine = true,
                                label = { Text(tr("Title")) }, modifier = Modifier.fillMaxWidth(), shape = Tile)
                            CoverMatches(kind, query) {
                                focus.clearFocus()
                                preview(it)
                            }
                        }
                        CoverPage.LINK -> {
                            val url = link.trim().toHttpUrlOrNull()
                            val valid = url != null && url.isHttps && url.username.isEmpty() && url.password.isEmpty()
                            OutlinedTextField(link, { link = it.take(4096) }, singleLine = true, shape = Tile,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                label = { Text("https://…") }, modifier = Modifier.fillMaxWidth())
                            Button(enabled = valid, onClick = { preview(CoverChoice(url.toString())) },
                                modifier = Modifier.fillMaxWidth(), shape = Tile) { Text(tr("Preview")) }
                        }
                        CoverPage.CROP -> source?.let { image ->
                            CropEditor(image, back = { page = CoverPage.OPTIONS }, apply = { finish(it) })
                        }
                    }
                }
            }
        }
    }
    return {
        query = title
        link = ""
        page = CoverPage.OPTIONS
    }
}

@Composable
private fun Choice(title: String, color: Color = Ink, action: () -> Unit) {
    Text(title, modifier = Modifier.fillMaxWidth().clip(Tile).background(Paper).clickable(onClick = action)
        .padding(horizontal = 14.dp, vertical = 15.dp), color = color, fontWeight = FontWeight.Medium)
}

@Composable
private fun CropEditor(image: CoverChoice, back: () -> Unit, apply: (CoverChoice) -> Unit) {
    var crop by rememberSaveable(image) { mutableStateOf(image.crop) }
    var failed by remember(image) { mutableStateOf(false) }
    var aspect by remember(image) { mutableFloatStateOf(0f) }
    Text(if (failed) tr("Cannot open this image. Choose another.") else tr("Pinch to zoom · Drag to reposition"),
        fontSize = 13.sp, color = if (failed) Signal else Muted)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = 230.dp).fillMaxWidth().aspectRatio(.71f).clip(Tile).background(Paper)
            .pointerInput(aspect) {
                if (aspect <= 0f) return@pointerInput
                detectTransformGestures { center, pan, zoom, _ ->
                    val old = crop ?: return@detectTransformGestures
                    val maxWidth = (.71f / aspect).coerceAtMost(1f)
                    val width = (old.width / zoom).coerceIn(maxWidth / 4, maxWidth)
                    val height = (width * aspect / .71f).coerceAtMost(1f)
                    val x = old.left + (center.x * (old.width - width) - pan.x * width) / size.width
                    val y = old.top + (center.y * (old.height - height) - pan.y * height) / size.height
                    crop = Crop(x.coerceIn(0f, 1f - width), y.coerceIn(0f, 1f - height), width, height)
                }
            }, contentAlignment = Alignment.Center) {
            AsyncImage(image.uri, "Cover preview", Modifier.matchParentSize().frame(crop),
                contentScale = ContentScale.FillBounds, onSuccess = {
                    val drawable = it.result.drawable
                    aspect = drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight.coerceAtLeast(1)
                    if (aspect <= 0f) failed = true
                    else if (crop == null) crop = centered(aspect)
                }, onError = { failed = true })
            if (aspect == 0f && !failed) CircularProgressIndicator(Modifier.size(28.dp))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = back) { Text(tr("Back"), color = Ink) }
        TextButton(enabled = aspect > 0, onClick = { crop = centered(aspect) }) { Text(tr("Reset")) }
        Button(enabled = !failed && aspect > 0 && crop != null, shape = Tile,
            onClick = { apply(image.copy(crop = crop)) }) { Text(tr("Use")) }
    }
}

private fun centered(aspect: Float): Crop {
    val width = (.71f / aspect).coerceAtMost(1f)
    val height = (aspect / .71f).coerceAtMost(1f)
    return Crop((1f - width) / 2, (1f - height) / 2, width, height)
}

internal fun Modifier.frame(crop: Crop?): Modifier = graphicsLayer {
    if (crop != null) {
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = 1f / crop.width
        scaleY = 1f / crop.height
        translationX = -size.width * crop.left / crop.width
        translationY = -size.height * crop.top / crop.height
    }
}
