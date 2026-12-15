package dev.folio.ui

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import dev.folio.data.CoverChoice
import dev.folio.data.saveImage
import kotlinx.coroutines.*
import java.io.File

internal class AvatarModel(app: Application) : AndroidViewModel(app) {
    private val folder = File(app.filesDir, "avatar")
    private val prefs = app.getSharedPreferences("profile", 0)
    var photo by mutableStateOf(prefs.getString("avatar", null)?.let { File(folder, it) })
        private set
    var saving by mutableStateOf(false)
        private set

    fun reset() {
        if (saving) return
        val old = photo ?: return
        prefs.edit().remove("avatar").apply()
        photo = null
        viewModelScope.launch(Dispatchers.IO) { old.delete() }
    }

    fun choose(uri: Uri) {
        if (saving) return
        saving = true
        viewModelScope.launch {
            val app = getApplication<Application>()
            try {
                photo = withContext(Dispatchers.IO) {
                    folder.mkdirs()
                    val next = File.createTempFile("avatar-", ".jpg", folder)
                    try {
                        saveImage(app, CoverChoice(uri.toString()), next)
                        check(prefs.edit().putString("avatar", next.name).commit())
                    } catch (e: Exception) {
                        next.delete()
                        throw e
                    }
                    folder.listFiles()?.filter { it != next }?.forEach { it.delete() }
                    next
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(app, tr("Cannot open this image. Choose another."), Toast.LENGTH_SHORT).show()
            } finally { saving = false }
        }
    }
}

@Composable
internal fun avatarModel(): AvatarModel = viewModel(LocalContext.current as ComponentActivity)

@Composable
internal fun Avatar(modifier: Modifier, fallback: @Composable () -> Unit) {
    val model = avatarModel()
    val angle = rememberInfiniteTransition(label = "Avatar").animateFloat(0f,360f,
        infiniteRepeatable(tween(12500, easing = LinearEasing)),label = "Ring")
    Box(modifier.clip(CircleShape).drawWithCache {
        val stroke = 3.dp.toPx()
        val brush = Brush.sweepGradient(listOf(Signal, Signal.copy(.8f), Ink.copy(.65f), Signal.copy(.45f), Signal))
        onDrawWithContent {
            drawContent()
            rotate(angle.value) { drawCircle(brush, size.minDimension/2 - stroke/2, style = Stroke(stroke)) }
        }
    }, contentAlignment = Alignment.Center) {
        fallback()
        model.photo?.let { AsyncImage(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
        if (model.saving) CircularProgressIndicator(Modifier.size(22.dp), color = Signal)
    }
}

@Composable
internal fun rememberPhotoPicker(): () -> Unit {
    val context = LocalContext.current
    val model = avatarModel()
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let(model::choose) }
    return {
        try {
            picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(context, tr("No image picker available"), Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
internal fun SupportDialog(close: () -> Unit) {
    val handler = LocalUriHandler.current
    val context = LocalContext.current
    AlertDialog(onDismissRequest = close, containerColor = Sheet,
        title = { Text(tr("Support author"), style = Mono) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("INDEX_IT is completely free, with no subscriptions or locked features. If you like the app, you can support me using the links below."))
                @Composable fun link(name: String, audience: String, url: String) {
                    Row(Modifier.fillMaxWidth().clip(Tile).background(Paper).clickable(role = Role.Button) {
                        try { handler.openUri(url) }
                        catch (_: IllegalArgumentException) {
                            Toast.makeText(context, tr("Could not open link"), Toast.LENGTH_SHORT).show()
                        }
                    }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(name, color = Ink, style = MaterialTheme.typography.titleMedium)
                            Text(tr(audience), color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        Text("↗", color = Signal, style = MaterialTheme.typography.titleLarge)
                    }
                }
                link("CloudTips", "For users in Russia", "https://pay.cloudtips.ru/p/c5367490")
                link("Boosty", "For everyone", "https://boosty.to/marusikko")
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(tr("Close")) } })
}
