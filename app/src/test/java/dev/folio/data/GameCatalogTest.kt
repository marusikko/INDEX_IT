package dev.folio.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class GameCatalogTest {
    @Test fun steamAppsOnly() {
        val hit = steamItems(Json.parseToJsonElement("""{"items":[{"type":"app","name":"Hades","id":1145360,"platforms":{"windows":true,"linux":false}},{"type":"bundle","id":1,"name":"Bundle"}]}""").jsonObject).single()
        assertEquals("steam:1145360",hit.id)
        assertEquals(listOf("PC"),hit.platforms)
        assertTrue(hit.image!!.endsWith("/1145360/library_600x900.jpg"))
    }
    @Test fun gogCoverAndMetadata() {
        val hit = gogItems(Json.parseToJsonElement("""{"products":[{"id":"42","title":"Game","releaseDate":"2007.10.26","developers":["Studio"],"operatingSystems":["windows"],"coverVertical":"https://example.org/poster.jpg"},{}]}""").jsonObject).single()
        assertEquals("gog:42",hit.id)
        assertEquals(2007,hit.year)
        assertEquals("Studio",hit.creator)
        assertEquals("https://example.org/poster.jpg",hit.image)
    }
}
