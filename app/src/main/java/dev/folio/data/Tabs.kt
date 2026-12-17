package dev.folio.data

// Removed tabs retain their IDs and entries, including across backup and sync.
internal const val ARCHIVED = Long.MAX_VALUE
internal fun List<Category>.visibleTabs() = filter { it.position != ARCHIVED }
internal fun List<Category>.normalizedTabs() = withTabs(visibleTabs().take(4).ifEmpty { take(1) }.map { it.id })
internal fun List<Category>.withTabs(ids: List<String>): List<Category> {
    require(ids.size in 1..4 && ids.distinct().size == ids.size)
    val tabs = associateBy { it.id }
    return ids.mapIndexed { i,id -> tabs.getValue(id).copy(position=i.toLong()) } +
        filterNot { it.id in ids }.sortedBy { it.id }.map { it.copy(position=ARCHIVED) }
}
