package dev.folio.data

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

internal object DriveBackup {
    private val client = OkHttpClient.Builder().followRedirects(false)
        .callTimeout(10, TimeUnit.MINUTES).build()
    private const val files = "https://www.googleapis.com/drive/v3/files"
    private const val uploads = "https://www.googleapis.com/upload/drive/v3/files"
    private const val name = "INDEX_IT.zip"

    suspend fun transfer(token: String, zip: File, merge: suspend (Boolean) -> Boolean) {
        var tag: String? = null
        fun <T> send(request: Request.Builder, consume: (ResponseBody) -> T): T {
            val call = client.newCall(request.header("Authorization", "Bearer $token").build())
            return call.execute().use {
                check(it.isSuccessful)
                tag = it.header("ETag")
                consume(checkNotNull(it.body))
            }
        }
        val query = HttpUrl.Builder().scheme("https").host("www.googleapis.com")
            .addPathSegments("drive/v3/files").addQueryParameter("spaces", "appDataFolder")
            .addQueryParameter("q", "name = '$name' and trashed = false")
            .addQueryParameter("orderBy", "modifiedTime desc").addQueryParameter("pageSize", "1")
        val id = send(Request.Builder().url(query.build())) {
            JSONObject(it.string()).getJSONArray("files").optJSONObject(0)?.getString("id")
        }
        var revision: String? = null
        if (id != null) {
            send(Request.Builder().url("$files/$id?fields=id,version")) { it.string() }
            revision = tag
            send(Request.Builder().url("$files/$id?alt=media")) { body ->
                zip.outputStream().use { out ->
                    val input = body.byteStream()
                    val buffer = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        check(total <= MAX_ARCHIVE)
                        out.write(buffer, 0, n)
                    }
                }
            }
        }
        if (merge(id != null)) {
            check(zip.length() in 1..MAX_ARCHIVE)
            val media = zip.asRequestBody("application/zip".toMediaType())
            val request = if (id == null) {
                val meta = """{"name":"$name","parents":["appDataFolder"]}"""
                val body = MultipartBody.Builder().setType("multipart/related".toMediaType())
                    .addPart(meta.toRequestBody("application/json".toMediaType())).addPart(media).build()
                Request.Builder().url("$uploads?uploadType=multipart").post(body)
            } else Request.Builder().url("$uploads/$id?uploadType=media").header("If-Match",checkNotNull(revision ?: tag)).patch(media)
            send(request) { JSONObject(it.string()).getString("id") }
        }

    }
}
