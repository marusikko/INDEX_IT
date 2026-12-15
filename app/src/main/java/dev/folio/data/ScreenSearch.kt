package dev.folio.data

import kotlinx.serialization.json.*

private fun JsonObject.field(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
private val titleId = Regex("tt[0-9]+")
private val supported = setOf("movie","tvSeries","tvMiniSeries","tvMovie","short","tvSpecial","video")

internal fun screenItems(response: JsonObject, source: String): List<CatalogItem> {
    val imdb = source == "IMDb"
    val rows = response[if (imdb) "d" else "metas"] as? JsonArray ?: return emptyList()
    return rows.mapNotNull { row ->
        val obj = row as? JsonObject ?: return@mapNotNull null
        val id = obj.field("id")?.takeIf { titleId.matches(it) } ?: return@mapNotNull null
        if (imdb && obj.field("qid") !in supported) return@mapNotNull null
        val name = obj.field(if (imdb) "l" else "name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val year = obj.field(if (imdb) "y" else "releaseInfo")?.take(4)?.toIntOrNull()?.takeIf { it in 1..9999 }
        val poster = if (imdb) (obj["i"] as? JsonObject)?.field("imageUrl")
            ?.takeIf { it.startsWith("https://m.media-amazon.com/") }
            else obj.field("poster")?.takeIf { it.startsWith("https://images.metahub.space/") }
        CatalogItem(id, name, year, poster, provider = source)
    }
}

internal fun combineScreens(groups: List<List<CatalogItem>>, query: String): List<CatalogItem> {
    val merged = linkedMapOf<String, CatalogItem>()
    for (index in 0 until (groups.maxOfOrNull { it.size } ?: 0)) {
        for (group in groups) {
            val item = group.getOrNull(index) ?: continue
            val old = merged[item.id]
            if (old == null || old.image == null && item.image != null) merged[item.id] = item
        }
    }
    return rankResults(merged.values.distinctBy { titleKey(it.title) to it.year }, query)
}
