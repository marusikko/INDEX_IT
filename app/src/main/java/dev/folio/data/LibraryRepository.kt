package dev.folio.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.random.Random

class LibraryRepository(private val db: LibraryDatabase, context: Context) {
    private val app = context.applicationContext
    private val deletedTabs = app.getSharedPreferences("removed-custom-tabs",0)
    private val dao = db.library()
    private val covers = File(app.filesDir, "covers")
    private val guard = Mutex()
    private var initialized = false

    val entries = flow {
        loadSamples()
        emitAll(dao.observe())
    }
    val categories = flow {
        loadSamples()
        emitAll(dao.observeCategories())
    }

    // A backup must keep its covers alive until the final byte has been written.
    private suspend fun <T> serialized(action: suspend () -> T): T = withContext(Dispatchers.IO) {
        guard.withLock {
            if (!initialized) {
                db.withTransaction {
                    if (!dao.seeded()) {
                        dao.mergeCategories(Category.defaults.mapIndexed { i, c -> c.copy(position = i.toLong()) })
                        dao.merge(samples)
                        dao.markSeeded(SeedMarker())
                    }
                }
                db.withTransaction {
                    dao.normalizePlatforms()
                    val tabs = dao.categories()
                    val missing = Category.defaults.filter { tab -> tabs.none { it.id == tab.id } }
                    if (missing.isNotEmpty()) dao.mergeCategories(missing)
                    if (tabs.none { it.kind == Kind.CUSTOM } && deletedTabs.all.isEmpty()) dao.insertCategory(Category.custom("Custom", CategoryIcon.WAVE))
                }
                // Reclaim any file left behind by an interrupted save or import.
                val live = dao.snapshot().flatMap { listOfNotNull(it.coverPath, it.drawingPath) }.toSet()
                covers.listFiles()?.filter { it.absolutePath !in live }?.forEach { it.delete() }
                saveTabs(dao.categories().normalizedTabs())
                initialized = true
            }
            action()
        }
    }

    suspend fun loadSamples() = serialized { Unit }

    suspend fun toggle(id: Long) = serialized { dao.toggle(id) }

    private suspend fun saveTabs(tabs: List<Category>) {
        dao.mergeCategories(tabs)
    }

    suspend fun arrange(ids: List<String>) = serialized {
        val tabs = dao.categories()
        require(ids.toSet() == tabs.visibleTabs().map { it.id }.toSet())
        saveTabs(tabs.withTabs(ids))
    }

    suspend fun removeTab(id: String) = serialized {
        val tabs = dao.categories()
        saveTabs(tabs.withTabs(tabs.visibleTabs().map { it.id } - id))
    }

    suspend fun purgeTab(id: String) = serialized {
        val removed = db.withTransaction {
            require(dao.categories().any { it.id == id && it.kind == Kind.CUSTOM && it.position == ARCHIVED })
            val items = dao.snapshot().filter { it.categoryId == id }
            dao.clearCategory(id)
            dao.deleteCategory(id)
            items
        }
        deletedTabs.edit().putBoolean(id,true).apply()
        removed.forEach { discard(it.coverPath); discard(it.drawingPath) }
    }

    suspend fun addTab(existing: String?, draft: Category): String = serialized {
        val tabs = dao.categories()
        val tab = if (existing != null) tabs.first { it.id == existing && it.position == ARCHIVED }
        else draft.also { require(it.kind == Kind.CUSTOM && tabs.none { t -> t.id == it.id }) }
        saveTabs((if (existing == null) tabs + tab else tabs).withTabs(tabs.visibleTabs().map { it.id } + tab.id))
        tab.id
    }

    suspend fun rename(id: String, label: String) = serialized {
        require(label.isNotBlank() && label.length <= Category.MAX_LENGTH && label.none { it.isISOControl() })
        val custom = dao.categories().first { it.id == id && it.kind == Kind.CUSTOM }
        saveTabs(listOf(custom.copy(label = label)))
    }

    suspend fun setIcon(id: String, icon: CategoryIcon) = serialized {
        val custom = dao.categories().first { it.id == id && it.kind == Kind.CUSTOM }
        saveTabs(listOf(custom.copy(icon = icon)))
    }

    suspend fun reorder(categoryId: String, visibleIds: List<Long>) = serialized {
        db.withTransaction {
            val current = dao.positions(categoryId)
            val selected = visibleIds.toHashSet()
            require(selected.size == visibleIds.size && current.count { it.id in selected } == selected.size)
            // A filtered drag only occupies the slots already belonging to the visible cards.
            val ids = visibleIds.iterator()
            val updates = current.mapIndexedNotNull { index, row ->
                val id = if (row.id in selected) ids.next() else row.id
                val position = index.toLong()
                if (row.id == id && row.shelfPosition == position) null else Position(id, position)
            }
            dao.move(updates)
        }
    }

    suspend fun stage(id: Long, value: Stage) = serialized {
        check(dao.updateStage(id, value) == 1)
    }

    suspend fun history(id: Long, raw:String) = serialized {
        val entry = dao.find(id) ?: return@serialized
        val notes = decodeNotes(raw)
        check(dao.update(entry.copy(history=raw.takeIf { notes.isNotEmpty() })) == 1)
    }

    suspend fun describe(id: Long, text: String) = serialized {
        require(text.length <= 20_000)
        check(dao.updateDescription(id, text) == 1)
    }

    suspend fun rate(id: Long, rating: Int?) = serialized {
        require(rating == null || rating in 1..10)
        check(dao.rate(id, rating) == 1)
    }

    suspend fun delete(id: Long) = serialized {
        val old = dao.find(id)
        dao.delete(id)
        discard(old?.coverPath)
        discard(old?.drawingPath)
    }

    private fun discard(path: String?) {
        if (path != null && File(path).parentFile == covers) File(path).delete()
    }

    // File names are immutable. Only publish them after all decoding and validation succeeds.
    // Do not let cancellation between commit and cleanup remove a now-referenced cover.
    private suspend fun <T> publish(
        stage: suspend (newCover: () -> File) -> T,
        commit: suspend (T) -> Unit
    ): T {
        val pending = mutableListOf<File>()
        try {
            val result = stage {
                covers.mkdirs()
                File.createTempFile("cover-", ".jpg", covers).also { pending.add(it) }
            }
            withContext(NonCancellable) {
                db.withTransaction { commit(result) }
                pending.clear()
            }
            return result
        } finally {
            pending.forEach { it.delete() }
        }
    }

    suspend fun add(entry: Entry, cover: CoverChoice?): Entry = serialized {
        // Time order on the shelf, with a random suffix for independent offline libraries.
        val id = System.currentTimeMillis() * 1_000_000L + Random.nextInt(1_000_000)
        if (entry.kind == Kind.CUSTOM) require(dao.categories().any { it.id == entry.categoryId })
        val fresh = entry.copy(id = id, title = entry.title.trim(), coverPath = null, shelfPosition = id)
        fresh.validate()
        publish({ allocate ->
            val path = cover?.let {
                val target = allocate()
                try {
                    saveImage(app, it, target)
                } catch (error: Exception) {
                    if (!it.online || error is kotlinx.coroutines.CancellationException) throw error
                    target.delete()
                    null
                }
            }
            fresh.copy(coverPath = path)
        }, dao::insert)
    }

    suspend fun moveEntry(id: Long, target: String) = serialized {
        db.withTransaction {
            val entry = checkNotNull(dao.find(id))
            require(dao.categories().visibleTabs().any { it.id == target })
            val position = (dao.positions(target).lastOrNull()?.shelfPosition ?: -1L) + 1
            check(dao.update(entry.copy(categoryId=target, shelfPosition=position)) == 1)
        }
    }

    suspend fun edit(draft: Entry, cover: CoverChoice?) = serialized {
        val old = checkNotNull(dao.find(draft.id))
        require(dao.categories().any { it.id == draft.categoryId && (it.kind == draft.kind || old.kind == draft.kind) })
        val next = draft.copy(history = old.history, drawingPath = old.drawingPath, favorite = old.favorite,
            shelfPosition = if (old.categoryId == draft.categoryId) old.shelfPosition
                else (dao.positions(draft.categoryId).lastOrNull()?.shelfPosition ?: -1L) + 1)
        next.validate()
        val original = old.coverPath?.let { CoverChoice(Uri.fromFile(File(it)).toString()) }
        publish({ allocate ->
            when (cover) {
                original -> old.coverPath
                null -> null
                else -> saveImage(app, cover, allocate())
            }
        }) { path -> check(dao.update(next.copy(coverPath = path)) == 1) }
        if (cover != original) discard(old.coverPath)
    }

    suspend fun draw(id: Long, bitmap: android.graphics.Bitmap) = serialized {
        val old = checkNotNull(dao.find(id))
        publish({ allocate ->
            val file = allocate()
            file.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
            file.absolutePath
        }) { path -> check(dao.update(old.copy(drawingPath = path)) == 1) }
        discard(old.drawingPath)
    }

    suspend fun setCover(id: Long, cover: CoverChoice?) = serialized {
        val old = dao.cover(id)
        publish({ allocate -> cover?.let { saveImage(app, it, allocate()) } }) { path ->
            check(dao.setCover(id, path) == 1)
        }
        discard(old)
    }

    suspend fun sync(token: String) = serialized {
        val zip = File.createTempFile("drive-", ".zip", app.cacheDir)
        val prefs = app.getSharedPreferences("drive-base", 0)
        val local = dao.snapshot()
        val tabs = dao.categories()
        val staged = mutableListOf<File>()
        var next = emptyList<Entry>()
        var nextTabs = tabs
        fun enabled() = app.getSharedPreferences("profile",0).getBoolean("sync",false)
        try {
            check(enabled())
            DriveBackup.transfer(token, zip) { exists ->
                val cloud = if (exists) zip.inputStream().use { stream ->
                    readArchive(stream,app.cacheDir) {
                        covers.mkdirs()
                        File.createTempFile("cover-", ".jpg", covers).also { staged.add(it) }
                    }
                } else Archive(emptyList(), emptyList())
                check(enabled())
                val baseline = local.mapNotNull { e -> prefs.getString(e.id.toString(),null)?.let { e.id to it } }.toMap()
                val localIds = local.mapTo(hashSetOf()) { it.id }
                // Preserve a locally removed entry in Drive without resurrecting it on every launch.
                val hidden = cloud.entries.filter {
                    deletedTabs.contains(it.categoryId) || local.isNotEmpty() &&
                    it.id !in localIds && prefs.getString(it.id.toString(),null) == fingerprint(it)
                }
                next = reconcile(local,cloud.entries - hidden.toSet(),baseline)
                val combined = next + hidden
                val remoteTabs = cloud.categories
                val useRemote = remoteTabs.isNotEmpty() && (local.isEmpty() ||
                    (prefs.getString("tabs",null) == tabs.toString() && tabs != remoteTabs))
                val available = remoteTabs.filterNot { deletedTabs.contains(it.id) }
                nextTabs = (if (useRemote) available + tabs else tabs + available).distinctBy { it.id }
                    .normalizedTabs()
                if (next.isEmpty()) return@transfer false
                val remote = cloud.entries.associateBy { it.id }
                val backupTabs = nextTabs + remoteTabs.filter { deletedTabs.contains(it.id) }
                val changed = backupTabs != remoteTabs || combined.size != remote.size ||
                    next.any { e -> remote[e.id]?.let(::fingerprint) != fingerprint(e) }
                if (next != local || nextTabs != tabs) {
                    val backup = android.util.AtomicFile(File(app.filesDir,"before-sync.zip"))
                    val output = backup.startWrite()
                    try {
                        writeArchive(object : java.io.FilterOutputStream(output) {
                            override fun write(b: ByteArray, off: Int, len: Int) = output.write(b,off,len)
                            override fun close() = flush()
                        },local,tabs)
                        backup.finishWrite(output)
                    } catch (e: Exception) { backup.failWrite(output); throw e }
                }
                if (changed) zip.outputStream().use { writeArchive(it,combined,backupTabs) }
                check(enabled())
                changed
            }
            if (next.isNotEmpty() && enabled()) withContext(NonCancellable) {
                val hashes = next.associate { it.id.toString() to fingerprint(it) }
                db.withTransaction {
                    dao.mergeCategories(nextTabs)
                    dao.merge(next)
                }
                val keep = next.flatMap { listOfNotNull(it.coverPath,it.drawingPath) }.toSet()
                staged.removeAll { it.absolutePath in keep }
                prefs.edit().apply {
                    hashes.forEach { (id,h) -> putString(id,h) }
                    putString("tabs",nextTabs.toString())
                }.apply()
            }
        } finally {
            zip.delete()
            staged.forEach { it.delete() }
        }
    }

    suspend fun exportTo(uri: Uri) = serialized {
        val entries = dao.snapshot()
        val stream = app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
        stream.use { writeArchive(it, entries, dao.categories()) }
    }

    suspend fun importFrom(uri: Uri): Int = serialized {
        val old = dao.snapshot().associate { it.id to it }
        val merged = publish({ allocate ->
            val stream = app.contentResolver.openInputStream(uri) ?: throw IOException()
            stream.use { readArchive(it, app.cacheDir, allocate) }
        }) { library ->
            val ids = dao.categories().map { it.id } + library.categories.map { it.id }
            dao.mergeCategories(Category.defaults.filter { it.id !in ids && library.entries.any { e -> e.categoryId == it.id } })
            dao.mergeCategories(library.categories)
            dao.merge(library.entries)
            dao.normalizePlatforms()
        }
        saveTabs(dao.categories().normalizedTabs())
        deletedTabs.edit().apply { merged.categories.forEach { remove(it.id) } }.apply()
        merged.entries.forEach { discard(old[it.id]?.coverPath); discard(old[it.id]?.drawingPath) }
        merged.entries.size
    }
}
