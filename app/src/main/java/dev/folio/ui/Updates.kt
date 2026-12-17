package dev.folio.ui

import android.content.Context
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

internal object Updates {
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
