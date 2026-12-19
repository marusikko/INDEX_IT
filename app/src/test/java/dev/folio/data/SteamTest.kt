package dev.folio.data

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class SteamTest {
    @Test fun releaseFromStore() {
        val response = Json.parseToJsonElement("""{"1145360":{"success":true,"data":{"release_date":{"coming_soon":false,"date":"Sep 17, 2020"}}}}""").jsonObject
        assertEquals(2020, steamYear(response,1145360))
        assertNull(steamYear(response,1145350))
    }

    @Test fun matchWithoutMixingSequels() {
        val game = CatalogItem("steam:1145360","Hades™",null,null)
        val wiki = CatalogItem("Q1","Hades",2020,null)
        assertEquals(2020,matchSteamYears(listOf(game,wiki)).first().year)
        assertNull(matchSteamYears(listOf(game,wiki.copy(title="Hades II"))).first().year)
        assertNull(matchSteamYears(listOf(game,wiki,wiki.copy(id="Q2",year=2018))).first().year)
    }
}
