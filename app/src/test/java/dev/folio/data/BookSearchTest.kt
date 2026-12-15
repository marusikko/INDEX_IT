package dev.folio.data

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test


class BookSearchTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    @Test fun findRussianEdition() {
        val fixture = """{"payload":{"data":[{"instance":{"id":71213359,"title":"Вниз по темной реке","date_written_at":"2021-01-01","persons":[{"role":"author","full_name":"Карен Одден"}],"cover_url":"/pub/c/cover/71213359.jpg"}}]}}"""
        val other = List(44) { CatalogItem("Q$it", "Вниз по волшебной реке", null, null) }
        val editions = json.decodeFromString<LitresResponse>(fixture).items()
        verify(other + editions)
    }

    private fun verify(items: List<CatalogItem>) {
        for (title in listOf("Вниз по темной реке", "ВНИЗ ПО ТЁМНОЙ РЕКЕ")) {
            val hit = rankResults(items, title).first()
            assertEquals("litres:71213359", hit.id)
            assertEquals("Карен Одден", hit.author)
            assertEquals(2021, hit.year)
            assertEquals("https://www.litres.ru/pub/c/cover/71213359.jpg", hit.image)
        }
    }

    @Test fun englishTitleRanksFirst() {
        val items = listOf("Down a Dark River sequel", "Down a Dark River").map { CatalogItem(it, it, null, null) }
        assertEquals(items.last(), rankResults(items, "down a dark river").first())
    }
}

