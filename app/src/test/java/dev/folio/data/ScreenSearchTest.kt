package dev.folio.data

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ScreenSearchTest {
    @Test fun excludesPeopleAndGames() {
        val data = Json.parseToJsonElement("""{"d":[{"id":"nm123","l":"A"},{"id":"tt1","l":"Game","qid":"videoGame"},{"id":"tt2","l":"Dark","qid":"tvSeries","y":2017}]}""").jsonObject
        val hit = screenItems(data, "IMDb").single()
        assertEquals("Dark", hit.title)
        assertEquals(2017, hit.year)
    }

    @Test fun preservesRemakesAndPrefersAvailablePoster() {
        val data = Json.parseToJsonElement("""{"metas":[{"id":"tt2","name":"Dark","releaseInfo":"2017–2020","poster":"https://images.metahub.space/poster/small/tt2/img"}]}""").jsonObject
        val other = listOf(CatalogItem("tt2","Dark",2017,null),CatalogItem("tt3","Dark",2020,null))
        val results = combineScreens(listOf(other, screenItems(data,"Cinemeta")), "Dark")
        assertEquals(2, results.size)
        assertNotNull(results.first().image)
    }
}
