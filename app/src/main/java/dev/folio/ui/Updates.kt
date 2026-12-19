package dev.folio.ui

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File
import dev.folio.BuildConfig
import dev.folio.data.catalogHttp
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Request
import org.json.JSONObject

internal fun newerVersion(tag: String, current: String): Boolean {
    fun parts(value:String): List<Int>? {
        val fields = value.removePrefix("v").split('.')
        if (fields.size !in 2..4) return null
        return fields.map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return null }
    }
    val a = parts(tag) ?: return false
    val b = parts(current) ?: return false
    for (i in 0..3) {
        val order = (a.getOrNull(i) ?: 0).compareTo(b.getOrNull(i) ?: 0)
        if (order != 0) return order > 0
    }
    return false
}

internal data class Release(val tag:String,val url:String,val digest:String,val bytes:Long)
internal object Updates {
    suspend fun latest():Release = withContext(Dispatchers.IO) {
        val query=Request.Builder().url("https://api.github.com/repos/marusikko/INDEX_IT/releases/latest")
            .header("Cache-Control","no-cache").build()
        catalogHttp.newCall(query).execute().use { response ->
            check(response.isSuccessful)
            val json=JSONObject(response.body!!.string())
            val tag=json.getString("tag_name")
            require(tag.matches(Regex("v?[0-9]+([.][0-9]+){1,3}")))
            val files=json.getJSONArray("assets")
            val apk=(0 until files.length()).map { files.getJSONObject(it) }.first { it.getString("name").endsWith(".apk") }
            Release(tag,apk.getString("browser_download_url"),apk.optString("digest"),apk.getLong("size"))
        }
    }

    suspend fun download(context:Context, release:Release, progress:(Float)->Unit):File = withContext(Dispatchers.IO) {
        require(release.url.startsWith("https://github.com/marusikko/INDEX_IT/releases/download/"+release.tag+"/"))
        require(release.bytes in 1L..250_000_000L)
        val dir=File(context.cacheDir,"updates").apply { mkdirs() }
        val file=File(dir,"INDEX_IT.apk")
        val client=catalogHttp.newBuilder().callTimeout(5,java.util.concurrent.TimeUnit.MINUTES).build()
        try {
            val digest=java.security.MessageDigest.getInstance("SHA-256")
            client.newCall(Request.Builder().url(release.url).build()).execute().use { response ->
                check(response.isSuccessful)
                val input=response.body!!.byteStream()
                file.outputStream().use { out ->
                    val buffer=ByteArray(65536)
                    var count=0L
                    while(true) {
                        ensureActive()
                        val read=input.read(buffer)
                        if (read<0) break
                        count+=read
                        check(count<=release.bytes)
                        digest.update(buffer,0,read)
                        out.write(buffer,0,read)
                        progress(count.toFloat()/release.bytes)
                    }
                    check(count==release.bytes)
                }
            }
            val hash=digest.digest().joinToString("") { "%02x".format(it) }
            if (release.digest.startsWith("sha256:")) check(release.digest=="sha256:"+hash)
            val pm=context.packageManager
            @Suppress("DEPRECATION")
            val pkg=checkNotNull(pm.getPackageArchiveInfo(file.path,android.content.pm.PackageManager.GET_SIGNATURES))
            @Suppress("DEPRECATION")
            val installed=pm.getPackageInfo(context.packageName,android.content.pm.PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            check(pkg.packageName==context.packageName && pkg.versionCode>installed.versionCode &&
                pkg.versionName==release.tag.removePrefix("v") && !pkg.signatures.isNullOrEmpty() &&
                pkg.signatures.contentEquals(installed.signatures))
            file
        } catch(e:Exception) { file.delete();throw e }
    }

    private val lock = Mutex()
    private const val DAY = 86_400_000L
    suspend fun check(context: Context): String? = withContext(Dispatchers.IO) {
        lock.withLock {
            val prefs = context.getSharedPreferences("github-releases",0)
            val now = System.currentTimeMillis()
            val last = prefs.getLong("lastCheck",0)
            if (last == 0L || now-last !in 0L until DAY) {
                prefs.edit().putLong("lastCheck",now).apply()
                try {
                    val request = Request.Builder().url("https://api.github.com/repos/marusikko/INDEX_IT/releases/latest")
                        .header("Accept","application/vnd.github+json").build()
                    catalogHttp.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            val tag = JSONObject(response.body!!.string()).getString("tag_name")
                            prefs.edit().putString("tag",tag).apply()
                        }
                    }
                } catch (_: java.io.IOException) {
                    // Keep the last successful response while offline.
                } catch (_: org.json.JSONException) { }
            }
            prefs.getString("tag",null)?.takeIf { newerVersion(it, BuildConfig.VERSION_NAME) }
        }
    }
}

@Composable
internal fun UpdateDialog(close:()->Unit, report:(String?)->Unit) {
    val context=androidx.compose.ui.platform.LocalContext.current
    var release by remember { mutableStateOf<Release?>(null) }
    var status by remember { mutableStateOf("Checking…") }
    var progress by remember { mutableFloatStateOf(-1f) }
    var apk by remember { mutableStateOf<File?>(null) }
    val scope=rememberCoroutineScope()
    fun install(file:File) {
        val uri=androidx.core.content.FileProvider.getUriForFile(context,context.packageName+".posters",file)
        try {
            if (!context.packageManager.canRequestPackageInstalls()) {
                status="Allow installation, then tap Install"
                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    android.net.Uri.parse("package:"+context.packageName)))
            } else {
                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW)
                    .setDataAndType(uri,"application/vnd.android.package-archive")
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION))
                close()
            }
        } catch (_:Exception) { status="Update failed" }
    }
    LaunchedEffect(Unit) {
        try {
            val found=Updates.latest()
            context.getSharedPreferences("github-releases",0).edit().putString("tag",found.tag)
                .putLong("lastCheck",System.currentTimeMillis()).apply()
            release=found.takeIf { newerVersion(it.tag,BuildConfig.VERSION_NAME) }
            report(release?.tag)
            status=if(release==null) "Up to date" else "Update available"
        } catch(e:CancellationException) { throw e } catch(_:Exception) { status="Update failed" }
    }
    AlertDialog(onDismissRequest=close,containerColor=Sheet,title={Text("INDEX_IT")},
        text={Column {
            Text(tr(status)+" "+(release?.tag ?: "v"+BuildConfig.VERSION_NAME))
            if(progress>=0f) {
                LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth().padding(vertical=12.dp),color=Signal)
                Text("${(progress*100).toInt()}%",style=Mono)
            }
        }},
        confirmButton={release?.let { found ->
            TextButton(enabled=progress<0f,onClick={
                val existing=apk
                if (existing!=null) install(existing) else scope.launch {
                    progress=0f
                    status="Downloading"
                    try {
                        val file=Updates.download(context,found) { progress=it }
                        apk=file
                        install(file)
                    } catch(e:CancellationException) { throw e } catch(_:Exception) { status="Update failed" }
                    finally { progress=-1f }
                }
            }) { Text(tr(if(apk==null) "Download" else "Install"),color=Signal) }
        }},
        dismissButton={TextButton(onClick=close){Text(tr(if(release==null) "Close" else "Cancel"))}})
}
