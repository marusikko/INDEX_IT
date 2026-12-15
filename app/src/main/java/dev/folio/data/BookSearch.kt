package dev.folio.data

import kotlinx.serialization.Serializable
import java.text.Normalizer

private val separators = Regex("[^\\p{L}\\p{N}]+")
internal fun titleKey(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC)
    .lowercase().replace('ё','е').replace(separators, " ").trim()

internal fun rankResults(items: List<CatalogItem>, title: String): List<CatalogItem> {
    val query = titleKey(title)
    return items.distinctBy { it.id }.sortedBy {
        val name = titleKey(it.title)
        when {
            name == query -> 0
            name.startsWith(query) -> 1
            name.contains(query) -> 2
            else -> 3
        }
    }.take(12)
}

@Serializable internal data class LitresResponse(val payload: Results? = null) {
    @Serializable data class Results(val data: List<Hit> = emptyList())
    @Serializable data class Hit(val instance: Edition? = null)
    @Serializable data class Person(val role: String = "", val full_name: String = "")
    @Serializable data class Edition(val id: Long, val title: String,
        val date_written_at: String? = null, val cover_url: String? = null,
        val persons: List<Person> = emptyList())

    fun items() = payload?.data.orEmpty().mapNotNull { hit ->
        val book = hit.instance ?: return@mapNotNull null
        if (book.id <= 0 || book.title.isBlank()) return@mapNotNull null
        val image = book.cover_url?.takeIf { it == "/pub/c/cover/${book.id}.jpg" }
            ?.let { "https://www.litres.ru$it" }
        CatalogItem("litres:${book.id}", book.title,
            book.date_written_at?.take(4)?.toIntOrNull()?.takeIf { it > 0 }, image,
            author = book.persons.filter { it.role == "author" }.take(3)
                .joinToString { it.full_name }.take(1024).ifBlank { null })
    }
}
