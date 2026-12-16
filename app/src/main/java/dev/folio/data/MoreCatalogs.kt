package dev.folio.data

import kotlinx.serialization.json.*

private fun JsonObject.str(k:String) = (get(k) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
private fun String?.yearValue() = this?.take(4)?.toIntOrNull()?.takeIf { it in 1..9999 }
private fun String?.https() = this?.replaceFirst("http://","https://")?.takeIf { it.startsWith("https://") }

internal fun appleItems(root:JsonObject, entity:String) = root["results"]?.jsonArray.orEmpty().mapNotNull {
    val row=it.jsonObject
    val id = (row.str("trackId") ?: row.str("collectionId"))?.toLongOrNull() ?: return@mapNotNull null
    val title = row.str("trackName") ?: row.str("collectionName") ?: return@mapNotNull null
    val thumb=row.str("artworkUrl100").https()
    val book=entity=="ebook"
    CatalogItem("apple:$id",title,row.str("releaseDate").yearValue(),thumb?.replace("100x100","600x600"),thumb,
        author=row.str("artistName").takeIf { book }, genres=row.str("primaryGenreName"),
        provider=if (book) "Apple Books" else "Apple TV")
}

internal fun googleItems(root:JsonObject) = root["items"]?.jsonArray.orEmpty().mapNotNull {
    val row=it.jsonObject
    val id=row.str("id")?.takeIf { it.matches(Regex("[A-Za-z0-9_-]+")) } ?: return@mapNotNull null
    val info=row["volumeInfo"]?.jsonObject ?: return@mapNotNull null
    CatalogItem("gb:$id",info.str("title") ?: return@mapNotNull null,info.str("publishedDate").yearValue(),
        info["imageLinks"]?.jsonObject?.str("thumbnail").https(),
        author=info["authors"]?.jsonArray?.joinToString { a -> a.jsonPrimitive.content }?.take(1024),provider="Google Books")
}

internal fun mazeItems(rows:JsonArray) = rows.mapNotNull {
    val show=it.jsonObject["show"]?.jsonObject ?: return@mapNotNull null
    val id=show.str("id")?.toLongOrNull() ?: return@mapNotNull null
    val image=show["image"] as? JsonObject
    CatalogItem("maze:$id",show.str("name") ?: return@mapNotNull null,show.str("premiered").yearValue(),
        image?.str("original").https(),image?.str("medium").https(),provider="TVmaze")
}

internal fun kinoItems(root:JsonObject) = root["docs"]?.jsonArray.orEmpty().mapNotNull {
    val row=it.jsonObject
    val id=row.str("id")?.toLongOrNull() ?: return@mapNotNull null
    val poster=row["poster"] as? JsonObject
    CatalogItem("kp:$id",row.str("name") ?: row.str("alternativeName") ?: return@mapNotNull null,
        row.str("year").yearValue(),poster?.str("url").https(),poster?.str("previewUrl").https(),
        minutes=row.str("movieLength")?.toIntOrNull()?.takeIf { it>0 },provider="Кинопоиск")
}

internal fun steamItems(root: JsonObject): List<CatalogItem> =
    (root["items"] as? JsonArray).orEmpty().mapNotNull { item ->
        val row = item as? JsonObject ?: return@mapNotNull null
        val id = row.str("id")?.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        if (row.str("type") != "app") return@mapNotNull null
        val systems = row["platforms"] as? JsonObject
        val platforms = mapOf("windows" to "PC", "mac" to "macOS", "linux" to "Linux")
            .filterKeys { systems?.str(it) == "true" }.values.toList()
        CatalogItem("steam:$id", row.str("name") ?: return@mapNotNull null, null,
            "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/$id/library_600x900.jpg",
            platforms = platforms, provider = "Steam")
    }

internal fun gogItems(root: JsonObject): List<CatalogItem> =
    (root["products"] as? JsonArray).orEmpty().mapNotNull { item ->
        val row = item as? JsonObject ?: return@mapNotNull null
        val id = row.str("id")?.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        val systems = (row["operatingSystems"] as? JsonArray).orEmpty().mapNotNull {
            when ((it as? JsonPrimitive)?.content) {
                "windows" -> "PC"
                "osx" -> "macOS"
                "linux" -> "Linux"
                else -> null
            }
        }
        CatalogItem("gog:$id", row.str("title") ?: return@mapNotNull null, row.str("releaseDate").yearValue(),
            (row.str("coverVertical") ?: row.str("coverHorizontal")).https(),
            creator = (row["developers"] as? JsonArray)?.joinToString { it.jsonPrimitive.content }?.take(256),
            platforms = systems, provider = "GOG")
    }
