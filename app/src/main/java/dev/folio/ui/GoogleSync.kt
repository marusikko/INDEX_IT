package dev.folio.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope

import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle

@Composable
internal fun rememberDrive(sync: (String) -> Unit, busy: Boolean): DriveToggle {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("profile",0) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("sync",false)) }
    var error by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    fun fail(e: Exception? = null) {
        val status = (e as? com.google.android.gms.common.api.ApiException)?.statusCode
        code = if (status != null) "$status · " + com.google.android.gms.common.api.CommonStatusCodes.getStatusCodeString(status)
            else e?.javaClass?.simpleName.orEmpty()
        error = true
    }
    var waiting by remember { mutableStateOf(false) }
    val client = remember(context) { Identity.getAuthorizationClient(context) }
    fun finish(result: AuthorizationResult) {
        waiting = false
        val token = result.accessToken
        if (token.isNullOrBlank()) fail()
        else {
            enabled = true
            prefs.edit().putBoolean("sync", true).apply()
            sync(token)
        }
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        waiting = false
        if (it.resultCode == Activity.RESULT_OK || it.data != null) try {
            finish(client.getAuthorizationResultFromIntent(it.data))
        } catch (e: Exception) { fail(e) } else fail()
    }
    fun authorize(interactive: Boolean) {
        if (waiting || busy) return
        waiting = true
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.appdata"))).build()
        val task = try { client.authorize(request) } catch (e: Exception) { waiting = false; fail(e); return }
        task.addOnSuccessListener { result ->
            if (waiting) {
                if (!result.hasResolution()) finish(result)
                else if (interactive) try {
                    consent.launch(IntentSenderRequest.Builder(checkNotNull(result.pendingIntent)).build())
                } catch (e: Exception) { waiting = false; fail(e) }
                else { waiting = false; fail() }
            }
        }.addOnFailureListener { waiting = false; fail(it) }
            .addOnCanceledListener { waiting = false; fail() }
    }
    DisposableEffect(Unit) { onDispose { waiting=false } }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (enabled && !waiting) authorize(false)
    }
    if (error) AlertDialog(onDismissRequest = { error = false }, containerColor = Sheet,
        title = { Text("Google Drive") },
        text = {
            Column {
                Text(tr("Google Drive authorization failed. Check account and OAuth setup."))
                if (code.isNotEmpty()) Text(code, style = Mono, color = Muted)
            }
        },
        confirmButton = { TextButton(onClick = { error = false; authorize(true) }) { Text(tr("Retry")) } },
        dismissButton = { TextButton(onClick = { error = false }) { Text(tr("Cancel")) } })
    return DriveToggle(enabled,waiting) { checked ->
        if (checked) authorize(true) else {
            enabled = false
            waiting = false
            prefs.edit().putBoolean("sync",false).apply()
        }
    }
}

internal data class DriveToggle(val enabled: Boolean, val pending: Boolean, val toggle: (Boolean) -> Unit)
