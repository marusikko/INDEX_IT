package dev.folio.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.*
import dev.folio.LibraryApp
import dev.folio.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class Order(val label: String) { SHELF("Shelf order"), NAME("Title A–Z"), SCORE("Rating"), DATE("By date") }
data class Selection(
    val categoryId: String = Kind.GAME.name,
    val query: String = "",
    val favorites: Boolean = false,
    val status: Stage? = null,
    val order: Order = Order.SHELF
)
data class Shelf(
    val selection: Selection,
    val all: List<Entry>,
    val categories: List<Category> = Category.defaults,
    val ready: Boolean = false,
    val archived: List<Category> = emptyList(),
    val pages: Map<String, List<Entry>> = emptyMap()
) {
    val selectedIndex = categories.indexOfFirst { it.id == selection.categoryId }.coerceAtLeast(0)

    fun itemsFor(categoryId: String) = pages[categoryId].orEmpty()
}

sealed interface Effect {
    data class Message(val text: String) : Effect
    data class Drawn(val id: Long) : Effect
    data class Edited(val id: Long) : Effect
    data class Created(val id: Long) : Effect
    data class Removed(val id: Long) : Effect
}

class LibraryViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val repository = (app as LibraryApp).repository
    private val tabPrefs = app.getSharedPreferences("last-tab",0)
    private val selection = MutableStateFlow(Selection(
        categoryId = saved.get<String>("categoryId") ?: tabPrefs.getString("id",null) ?: Kind.GAME.name,
        favorites = saved["favorites"] ?: false,
        query = saved["query"] ?: "",
        status = saved["status"],
        order = saved["order"] ?: Order.SHELF
    ))
    private val events = Channel<Effect>(Channel.UNLIMITED)
    val effects = events.receiveAsFlow()
    private val pending = MutableStateFlow<String?>(null)
    val busy = pending.asStateFlow()
    private val writes = Mutex()

    // Page changes reuse the same lists and counts. Only data and filters rebuild the index.
    private val filters = selection.map { it.copy(categoryId = "") }.distinctUntilChanged()
    private val previewTabs = MutableStateFlow<List<Category>?>(null)
    private val indexed = combine(repository.entries, filters) { entries, filter ->
        val all = entries
        val query = filter.query.trim()
        val pages = all.asSequence().filter {
            (filter.status == null || it.stage == filter.status) && (!filter.favorites || it.favorite) &&
                (query.isEmpty() || it.title.contains(query, ignoreCase = true))
        }.groupBy { it.categoryId }.mapValues { (_, matches) ->
            when (filter.order) {
                Order.SHELF -> matches
                Order.NAME -> matches.sortedBy { it.title.lowercase() }
                Order.SCORE -> matches.sortedByDescending { it.rating }
                Order.DATE -> matches.sortedByDescending { it.finishedOn }
            }
        }
        Shelf(filter, all, ready = true, pages = pages)
    }.flowOn(Dispatchers.Default)

    val state = combine(indexed, selection, repository.categories, previewTabs) { shelf, selected, savedTabs, preview ->
        val tabs = preview ?: savedTabs
        val visible = tabs.visibleTabs()
        val id = visible.firstOrNull { it.id == selected.categoryId }?.id ?: visible.first().id
        shelf.copy(selection = selected.copy(categoryId = id), categories = visible,
            archived = tabs.filter { it.position == ARCHIVED })
    }.catch {
        events.send(Effect.Message("Could not open the library"))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Shelf(selection.value, emptyList()))

    fun change(next: Selection) {
        if (next.categoryId != selection.value.categoryId) tabPrefs.edit().putString("id",next.categoryId).apply()
        saved["categoryId"] = next.categoryId
        saved["favorites"] = next.favorites
        saved["query"] = next.query
        saved["status"] = next.status
        saved["order"] = next.order
        selection.value = next
    }

    private fun execute(error: String, progress: String? = null, block: suspend () -> Unit) {
        if (progress != null && !pending.compareAndSet(null, progress)) return
        viewModelScope.launch {
            try {
                writes.withLock { block() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                events.send(Effect.Message(error))
            } finally {
                if (progress != null) pending.value = null
            }
        }
    }

    fun moveEntry(id: Long, target: String) = execute("Could not save changes. Check the cover and free space.") {
        repository.moveEntry(id,target)
    }

    fun toggle(id: Long) = execute("Could not change favorite") { repository.toggle(id) }
    fun arrange(ids: List<String>) = execute("Could not save shelf order") { repository.arrange(ids) }
    private fun currentTabs() = previewTabs.value ?: (state.value.categories + state.value.archived)

    // Render changes immediately, even when Drive is holding the write lock.
    private fun updateTabs(next: List<Category>, persist: suspend () -> Unit) {
        previewTabs.value = next
        execute("Could not save shelf order") {
            try {
                persist()
                kotlinx.coroutines.withTimeoutOrNull(3000) { repository.categories.first { it == next } }
            } finally {
                if (previewTabs.value === next) previewTabs.value = null
            }
        }
    }

    fun purgeTab(id: String) {
        val tabs = currentTabs()
        if (tabs.none { it.id == id && it.kind == Kind.CUSTOM && it.position == ARCHIVED }) return
        updateTabs(tabs.filterNot { it.id == id }) { repository.purgeTab(id) }
    }

    fun removeTab(id: String) {
        val tabs = currentTabs()
        val ids = tabs.visibleTabs().map { it.id } - id
        if (ids.isEmpty()) return
        updateTabs(tabs.withTabs(ids)) { repository.removeTab(id) }
        if (state.value.selection.categoryId == id) change(selection.value.copy(categoryId=ids.first()))
    }

    fun addTab(id: String?) {
        val tabs = currentTabs()
        val visible = tabs.visibleTabs()
        if (visible.size >= 4) return
        val tab = if (id != null) tabs.firstOrNull { it.id == id && it.position == ARCHIVED } ?: return
        else {
            val label = generateSequence(1) { it + 1 }.map { if (it == 1) "Custom" else "Custom $it" }
                .first { candidate -> tabs.none { it.label == candidate } }
            Category.custom(label,CategoryIcon.TILES).copy(id="user/" + java.util.UUID.randomUUID())
        }
        val next = (if (id == null) tabs + tab else tabs).withTabs(visible.map { it.id } + tab.id)
        updateTabs(next) { repository.addTab(id,tab) }
        change(Selection(categoryId = tab.id))
    }
    fun rename(id: String, label: String) = execute("Could not save changes. Check the cover and free space.") { repository.rename(id,label) }
    fun setIcon(id: String, icon: CategoryIcon) = execute("Could not save icon") { repository.setIcon(id,icon) }

    fun reorder(categoryId: String, ids: List<Long>) = execute("Could not save shelf order") {
        repository.reorder(categoryId, ids)
    }
    fun rate(id: Long, value: Int?) = execute("Could not save rating") { repository.rate(id, value) }
    fun stage(id: Long, value: Stage) = execute("Could not save status") { repository.stage(id, value) }
    private val edits = mutableMapOf<Long, Job>()

    private val historyWrites = mutableMapOf<Long,Job>()
    fun history(id: Long, raw:String, immediate:Boolean) {
        historyWrites.remove(id)?.cancel()
        fun save() = execute("Could not save description") { repository.history(id,raw) }
        if (immediate) save() else historyWrites[id]=viewModelScope.launch {
            delay(350)
            historyWrites.remove(id)
            save()
        }
    }

    fun describe(id: Long, text: String, immediate: Boolean) {
        edits.remove(id)?.cancel()
        fun commit() = execute("Could not save description") { repository.describe(id, text) }
        if (immediate) commit() else edits[id] = viewModelScope.launch {
            delay(350)
            edits.remove(id)
            commit()
        }
    }

    fun cover(id: Long, choice: CoverChoice?) = execute("Could not open this image. Try another photo.", "Saving cover") {
        repository.setCover(id, choice)
    }
    fun remove(id: Long) = execute("Could not delete entry") {
        edits.remove(id)?.cancel()
        repository.delete(id)
        events.send(Effect.Removed(id))
    }
    fun draw(id: Long, image: android.graphics.Bitmap) = execute("Could not save drawing", "Saving drawing") {
        repository.draw(id, image)
        events.send(Effect.Drawn(id))
    }
    fun edit(entry: Entry, cover: CoverChoice?) = execute("Could not save changes. Check the cover and free space.", "Saving changes") {
        repository.edit(entry, cover)
        change(selection.value.copy(categoryId = entry.categoryId))
        events.send(Effect.Edited(entry.id))
    }

    fun create(entry: Entry, cover: CoverChoice?) = execute("Could not save entry. Check the image and free space.", "Saving entry") {
        val result = repository.add(entry, cover)
        change(selection.value.copy(categoryId = entry.categoryId, query = "", favorites = false, status = null))
        events.send(Effect.Created(result.id))
        if (cover != null && result.coverPath == null) {
            events.send(Effect.Message("Entry saved without a cover. Tap Change cover to retry."))
        }
    }
    fun sync(token: String) = execute("Google Drive sync failed. Check access and connection.", "Google Drive") {
        repository.sync(token)
        getApplication<Application>().getSharedPreferences("profile",0).edit().putLong("syncTime",System.currentTimeMillis()).apply()
    }

    fun export(uri: Uri) = execute("Export failed. Check free space and try again.", "Exporting library") {
        repository.exportTo(uri)
        events.send(Effect.Message("Library exported"))
    }
    fun restore(uri: Uri) = execute("Import failed. Choose a valid library ZIP.", "Importing library") {
        val count = repository.importFrom(uri)
        events.send(Effect.Message(tr("Imported entries") + " · $count"))
    }
}
