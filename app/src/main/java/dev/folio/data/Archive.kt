package dev.folio.data

import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

private const val MANIFEST = "library.json"
private const val FORMAT = "dev.folio.library/6"
private const val MAX_RECORDS = 50_000
private const val MAX_JSON = 32L * 1024 * 1024
private const val MAX_COVER = 8L * 1024 * 1024
internal const val MAX_ARCHIVE = 1024L * 1024 * 1024

private fun Entry.imageName() = "covers/$id.jpg"

internal data class Archive(val entries: List<Entry>, val categories: List<Category>)

internal fun writeArchive(output: OutputStream, entries: List<Entry>, categories: List<Category>) {
    require(entries.size <= MAX_RECORDS)
    val photos = entries.flatMap { entry -> listOfNotNull(
        entry.coverPath?.let { entry.imageName() to File(it) },
        entry.drawingPath?.let { "drawings/${entry.id}.png" to File(it) }
    ) }
    require(photos.sumOf { it.second.length() } <= MAX_ARCHIVE - MAX_JSON - 16 * 1024 * 1024)
    ZipOutputStream(output.buffered()).use { zip ->
        val manifest = ZipEntry(MANIFEST)
        zip.putNextEntry(manifest)
        val json = JsonWriter(zip.writer())
        json.beginObject()
        json.name("format").value(FORMAT)
        json.name("categories").beginArray()
        categories.forEach { category ->
            json.beginObject()
            json.name("id").value(category.id)
            json.name("label").value(category.label)
            json.name("icon").value(category.icon.name)
            json.name("createdAt").value(category.createdAt)
            if (category.position == ARCHIVED) json.name("archived").value(true)
            json.endObject()
        }
        json.endArray()
        json.name("entries").beginArray()
        entries.forEach { e ->
            json.beginObject()
            json.name("id").value(e.id.toString())
            json.name("title").value(e.title)
            json.name("kind").value(e.kind.name)
            json.name("categoryId").value(e.categoryId)
            json.name("shelfPosition").value(e.shelfPosition.toString())
            json.name("year").value(e.year.toLong())
            json.name("stage").value(e.stage.name)
            json.name("favorite").value(e.favorite)
            e.rating?.let { json.name("rating").value(it.toLong()) }
            e.platform?.let { json.name("platform").value(it) }
            e.author?.let { json.name("author").value(it) }
            e.minutes?.let { json.name("minutes").value(it.toLong()) }
            json.name("description").value(e.description)
            e.history?.let { json.name("history").value(it) }
            e.finishedOn?.let { json.name("finishedOn").value(it) }
            e.catalogId?.let { json.name("catalogId").value(it) }
            e.creator?.let { json.name("creator").value(it) }
            e.genres?.let { json.name("genres").value(it) }
            json.name("cover").value(e.coverPath != null)
            json.name("drawing").value(e.drawingPath != null)
            json.endObject()
        }
        json.endArray()
        json.endObject()
        json.flush()
        zip.closeEntry()
        require(manifest.size <= MAX_JSON)
        zip.setLevel(0)
        for ((name, file) in photos) {
            require(file.length() in 1..MAX_COVER)
            zip.putNextEntry(ZipEntry(name))
            file.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
    }
}

private data class Record(val entry: Entry, val hasCover: Boolean, val drawing: Boolean)

private fun JsonReader.record(): Record {
    var id: Long? = null
    var title: String? = null
    var kind: Kind? = null
    var categoryId: String? = null
    var position: Long? = null
    var year: Int? = null
    var stage: Stage? = null
    var favorite: Boolean? = null
    var rating: Int? = null
    var platform: String? = null
    var minutes: Int? = null
    var author: String? = null
    var hasCover: Boolean? = null
    var drawing = false
    var history: String? = null
    var finishedOn: String? = null
    var description = ""
    var catalogId: String? = null
    var creator: String? = null
    var genres: String? = null
    beginObject()
    val keys = mutableSetOf<String>()
    while (hasNext()) {
        val name = nextName()
        require(keys.add(name))
        when (name) {
            "id" -> id = nextString().toLong()
            "title" -> title = nextString()
            "kind" -> kind = Kind.valueOf(nextString())
            "categoryId" -> categoryId = nextString()
            "shelfPosition" -> position = nextString().toLong()
            "year" -> year = nextInt()
            "stage" -> stage = Stage.valueOf(nextString())
            "favorite" -> favorite = nextBoolean()
            "rating" -> rating = nextInt()
            "platform" -> platform = nextString()
            "author" -> author = nextString()
            "minutes" -> minutes = nextInt()
            "drawing" -> drawing = nextBoolean()
            "cover" -> hasCover = nextBoolean()
            "history" -> history = nextString()
            "finishedOn" -> finishedOn = nextString()
            "description" -> description = nextString()
            "catalogId" -> catalogId = nextString()
            "creator" -> creator = nextString()
            "genres" -> genres = nextString()
            else -> throw IllegalArgumentException("Unknown field")
        }
    }
    endObject()
    val entry = Entry(
        requireNotNull(id), requireNotNull(title), requireNotNull(kind), requireNotNull(year),
        requireNotNull(stage), rating, requireNotNull(favorite), platform, minutes, author,
        history = history, finishedOn = finishedOn, description = description, catalogId = catalogId, creator = creator, genres = genres,
        categoryId = categoryId ?: requireNotNull(kind).name, shelfPosition = position ?: requireNotNull(id)
    )
    entry.validate()
    return Record(entry, requireNotNull(hasCover), drawing)
}

private data class ManifestData(val categories: List<Category>, val records: List<Record>)

private fun readManifest(input: InputStream): ManifestData = with(JsonReader(input.reader())) {
    beginObject()
    require(nextName() == "format")
    val format = nextString()
    require(format in setOf(FORMAT, "dev.folio.library/5", "dev.folio.library/4", "dev.folio.library/3", "dev.folio.library/2", "dev.folio.library/1"))
    val categories = mutableMapOf<String, Category>()
    if (format == FORMAT || format == "dev.folio.library/5" || format == "dev.folio.library/4" || format == "dev.folio.library/3") {
        require(nextName() == "categories")
        beginArray()
        while (hasNext()) {
            require(categories.size < MAX_RECORDS)
            beginObject()
            val stableId = if (format == FORMAT) {
                require(nextName() == "id")
                nextString().also { require(it.startsWith("user/") && it.length in 6..160 || Category.defaults.any { c -> c.id == it }) }
            } else null
            require(nextName() == "label")
            val label = nextString()
            require(nextName() == "icon")
            val icon = CategoryIcon.valueOf(nextString())
            require(nextName() == "createdAt")
            val legacy = Category.custom(label, icon, nextLong())
            val hidden = hasNext() && nextName() == "archived" && nextBoolean()
            val category = legacy.copy(id = stableId ?: legacy.id, label = label, position = if (hidden) ARCHIVED else categories.size.toLong())
            require(categories.put(category.id, category) == null)
            endObject()
        }
        endArray()
    }
    require(nextName() == "entries")
    beginArray()
    val ids = mutableSetOf<Long>()
    val records = mutableListOf<Record>()
    while (hasNext()) {
        require(records.size < MAX_RECORDS)
        val item = record()
        require(!item.entry.categoryId.startsWith("user/") || item.entry.categoryId in categories)
        require(ids.add(item.entry.id))
        records.add(item)
    }
    endArray()
    endObject()
    require(peek() == JsonToken.END_DOCUMENT)
    ManifestData(categories.values.toList(), records)
}

// Enforce the bound on decompressed bytes as well as the ZIP's declared size.
private class LimitedStream(private val source: InputStream, var remaining: Long) : InputStream() {
    override fun read(): Int = source.read().also {
        if (it != -1) require(--remaining >= 0)
    }

    override fun read(bytes: ByteArray, offset: Int, length: Int): Int =
        source.read(bytes, offset, length).also {
            if (it > 0) {
                remaining -= it
                require(remaining >= 0)
            }
        }
}

private fun <T> ZipFile.checked(name: String, limit: Long, read: (InputStream) -> T): T {
    val item = requireNotNull(getEntry(name))
    require(item.size in 1..limit)
    return CheckedInputStream(getInputStream(item), CRC32()).use { stream ->
        val limited = LimitedStream(stream, item.size)
        val result = read(limited)
        require(limited.remaining == 0L && stream.read() == -1 && stream.checksum.value == item.crc)
        result
    }
}

internal fun readArchive(input: InputStream, cache: File, allocate: () -> File): Archive {
    val temp = File.createTempFile("folio-", ".zip", cache)
    try {
        temp.outputStream().use { LimitedStream(input, MAX_ARCHIVE).copyTo(it) }
        return ZipFile(temp).use { zip ->
            require(zip.size() in 1..(2 * MAX_RECORDS + 1))
            val (categories, records) = zip.checked(MANIFEST, MAX_JSON, ::readManifest)
            require(zip.size() == 1 + records.count { it.hasCover } + records.count { it.drawing })
            var remaining = MAX_ARCHIVE
            fun unpack(name: String, drawing: Boolean): String {
                val file = allocate()
                zip.checked(name, minOf(remaining, MAX_COVER)) { source ->
                    file.outputStream().use { source.copyTo(it) }
                }
                remaining -= file.length()
                validateCover(file, drawing)
                return file.absolutePath
            }
            val entries = records.map { (entry, hasCover, drawing) ->
                entry.copy(coverPath = if (hasCover) unpack(entry.imageName(), false) else null,
                    drawingPath = if (drawing) unpack("drawings/${entry.id}.png", true) else null)
            }
            Archive(entries, categories)
        }
    } finally {
        temp.delete()
    }
}
