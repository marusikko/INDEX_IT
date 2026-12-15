package dev.folio.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope

@Composable
internal fun rememberGoogleSync(sync: (String, Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    var step by remember { mutableStateOf("") }
    var upload by rememberSaveable { mutableStateOf(false) }
    val client = remember(context) { Identity.getAuthorizationClient(context) }
    fun finish(result: AuthorizationResult) {
        val token = result.accessToken
        if (token.isNullOrBlank()) step = "error"
        else {
            step = ""
            sync(token, upload)
        }
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode != Activity.RESULT_OK) step = ""
        else try {
            finish(client.getAuthorizationResultFromIntent(it.data))
        } catch (_: Exception) { step = "error" }
    }
    fun authorize() {
        step = "pending"
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.appdata"))).build()
        client.authorize(request).addOnSuccessListener(context as Activity) { result ->
            if (step == "pending") {
                if (!result.hasResolution()) finish(result)
                else try {
                    step = ""
                    consent.launch(IntentSenderRequest.Builder(checkNotNull(result.pendingIntent)).build())
                } catch (_: Exception) { step = "error" }
            }
        }.addOnFailureListener(context) { if (step == "pending") step = "error" }
    }
    if (step.isNotEmpty()) AlertDialog(onDismissRequest = { step = "" }, containerColor = Sheet,
        title = { Text("Google Drive") },
        text = {
            when (step) {
                "choose" -> Column {
                    TextButton(onClick = { upload = true; step = "confirm" }) { Text(tr("Phone → Google Drive")) }
                    TextButton(onClick = { upload = false; step = "confirm" }) { Text(tr("Google Drive → Phone")) }
                }
                "pending" -> LinearProgressIndicator()
                "error" -> Text(tr("Google Drive authorization failed. Check account and OAuth setup."))
                else -> Text(if (upload) tr("Replace the Google Drive backup with this library?")
                    else tr("Matching entries and covers will be replaced by the versions in this backup. Other entries will stay in your library."))
            }
        },
        confirmButton = { if (step == "confirm") Button(onClick = { authorize() }) { Text(tr("Continue")) } },
        dismissButton = { TextButton(onClick = { step = "" }) { Text(tr("Cancel")) } })
    return { step = "choose" }
}
