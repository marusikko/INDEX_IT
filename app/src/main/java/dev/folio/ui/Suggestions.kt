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

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
private fun Lookup(kind: Kind, query: String, content: @Composable (List<CatalogItem>) -> Unit) {
    var retry by remember { mutableIntStateOf(0) }
    key(kind, query, retry, language) {
        var results by remember { mutableStateOf<List<CatalogItem>?>(null) }
        var error by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            delay(420)
            try {
                results = Catalog.search(kind, query, language)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
            }
        }
        when {
            error -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Catalog unavailable"), style = Mono, color = Muted, modifier = Modifier.weight(1f))
                TextButton(onClick = { retry++ }) { Text(tr("Retry")) }
            }
            results == null -> LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            results!!.isEmpty() -> Text(tr("No matches"), style = Mono, color = Muted)
            else -> content(results.orEmpty())
        }
    }
}

@Composable
fun Suggestions(
    kind: Kind, query: String, existing: List<Entry>, dismiss: () -> Unit, choose: (CatalogItem) -> Unit
) {
    Column(Modifier.fillMaxWidth().clip(Tile).background(Paper).padding(horizontal = 12.dp, vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("ONLINE"), Modifier.weight(1f), color = Muted, style = Mono, letterSpacing = 2.sp)
            TextButton(onClick = dismiss) { Text(tr("Enter manually"), color = Ink) }
        }
        if (kind == Kind.MOVIE) {
            val handler = androidx.compose.ui.platform.LocalUriHandler.current
            val context = androidx.compose.ui.platform.LocalContext.current
            TextButton(onClick = {
                try { handler.openUri("https://www.kinopoisk.ru/index.php?kp_query=" + android.net.Uri.encode(query)) }
                catch (_: IllegalArgumentException) { android.widget.Toast.makeText(context,tr("Could not open link"),0).show() }
            }) { Text("Кинопоиск ↗") }
        }
        Lookup(kind, query) { results ->
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 242.dp)) {
                items(results, key = { it.id }) { hit ->
                    Row(Modifier.fillMaxWidth().clickable { choose(hit) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(38.dp, 54.dp).clip(RoundedCornerShape(5.dp)).background(Ink),
                            contentAlignment = Alignment.Center) {
                            Text(hit.title.take(1), color = Color.White)
                            AsyncImage(hit.thumb, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                        }
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(hit.title, fontWeight = FontWeight.Medium, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, lineHeight = 19.sp)
                            Text(hit.summary, color = Muted, fontSize = 12.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                            if (existing.any { it.kind == kind && (it.catalogId == hit.id ||
                                (it.title.equals(hit.title, true) && it.year == hit.year)) }) {
                                Text(tr("In library"), style = Mono, color = Signal)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun CoverMatches(kind: Kind, query: String, choose: (CoverChoice) -> Unit) {
    if (query.trim().length < 2) {
        Text(tr("Enter at least two characters"), color = Muted, fontSize = 14.sp)
        return
    }
    Lookup(kind, query.trim()) { results ->
        val alternatives by produceState<List<CatalogItem>?>(null, results) {
            value = Catalog.alternatives(query, results)
        }
        val images = (results + alternatives.orEmpty()).filter { it.image != null }
            .distinctBy { it.image?.substringBefore('?') }
        if (alternatives == null) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
        if (images.isEmpty() && alternatives != null) Text(tr("No covers found"), color = Muted)
        else LazyVerticalGrid(GridCells.Adaptive(92.dp), Modifier.fillMaxWidth().heightIn(max = 340.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(images, key = { it.image!! }) { item ->
                Column(Modifier.clip(Tile).clickable { choose(CoverChoice(item.image!!)) }) {
                    AsyncImage(item.image, item.title, Modifier.fillMaxWidth().aspectRatio(.71f).clip(Tile)
                        .background(Paper), contentScale = ContentScale.Crop)
                    Text(item.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    Text(item.summary, fontSize = 11.sp, lineHeight = 13.sp, color = Muted,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
