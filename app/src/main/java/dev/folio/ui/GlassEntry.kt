package dev.folio.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import java.io.File

/** The editor floats over the blurred library. Detail pages borrow colour from the
 * current artwork, sampled at very low resolution to avoid a second full-size bitmap. */
@Composable
internal fun GlassEntryLight(cover: String?, editing: Boolean = false) {
    if (glass2) { Box(Modifier.fillMaxSize().satinSky()); return }
    val sheet = Sheet
    val signal = Signal
    Box(Modifier.fillMaxSize()) {
        if (cover != null) {
            val context = LocalContext.current
            val source = remember(context, cover) {
                ImageRequest.Builder(context).data(File(cover)).size(8, 12)
                    .precision(Precision.EXACT).crossfade(380).build()
            }
            AsyncImage(source, contentDescription = null, modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low,
                alpha = if (editing) .34f else .78f)
        }
        Spacer(Modifier.matchParentSize().drawWithCache {
            val veil = Brush.verticalGradient(
                0f to sheet.copy(.56f),
                .32f to sheet.copy(if (editing) .26f else .07f),
                1f to sheet.copy(.55f)
            )
            val warm = Brush.radialGradient(listOf(signal.copy(.15f), Color.Transparent),
                center = Offset(size.width * .07f, size.height * .17f), radius = size.maxDimension * .46f)
            val cool = Brush.radialGradient(listOf(Color(0xff749ade).copy(.22f), Color.Transparent),
                center = Offset(size.width * .93f, size.height * .68f), radius = size.maxDimension * .5f)
            onDrawBehind {
                drawRect(veil)
                drawRect(warm)
                drawRect(cool)
            }
        })
    }
}

@Composable
internal fun glassOutlineColors() = OutlinedTextFieldDefaults.colors(
    unfocusedBorderColor = Color.Transparent,
    focusedBorderColor = Signal.copy(.58f),
    unfocusedTextColor = Ink,
    focusedTextColor = Ink,
    unfocusedPlaceholderColor = Muted,
    focusedPlaceholderColor = Muted,
    cursorColor = Signal
)

@Composable
internal fun Modifier.glassFilterChoice(active: Boolean) =
    padding(horizontal = 6.dp, vertical = 2.dp).heightIn(min = 44.dp)
        .then(if (active) Modifier.glassPane(CircleShape, tint = Signal, strength = .13f) else Modifier)
        .clip(CircleShape).semantics { selected = active }
