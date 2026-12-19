package dev.folio.data

import android.util.LruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.QueryMap
import retrofit2.http.Url
import java.util.concurrent.TimeUnit

data class CatalogItem(
    val id: String,
    val title: String,
    val year: Int?,
    val image: String?,
    val thumb: String? = image,
    val author: String? = null,
    val creator: String? = null,
    val genres: String? = null,
    val minutes: Int? = null,
    val platforms: List<String> = emptyList(),
    val provider: String? = null
) : java.io.Serializable {
    val source get() = provider ?: if (id.startsWith("litres:")) "Литрес" else if (id.startsWith("/works/")) "Open Library" else "Wikipedia"
    val summary get() = listOfNotNull(year?.toString(), author ?: creator, source).joinToString(" · ")
}

@Serializable
private data class Books(val docs: List<Book> = emptyList())
@Serializable
private data class Book(
    val key: String,
    val title: String,
    val first_publish_year: Int? = null,
    val author_name: List<String>? = null,
    val cover_i: Long? = null
)
@Serializable
private data class WikiResult(val query: Pages? = null, val error: JsonObject? = null)
@Serializable
private data class Pages(val pages: List<Page> = emptyList())
@Serializable
private data class Page(
    val title: String,
    val index: Int = 99,
    val thumbnail: Thumbnail? = null,
    val description: String = "",
    val pageprops: PageProps? = null
)
@Serializable
private data class PageProps(val wikibase_item: String? = null)
@Serializable
private data class Thumbnail(val source: String)

private interface CatalogApi {
    @GET
    suspend fun work(@Url endpoint: String): JsonObject

    @GET
    suspend fun series(@Url endpoint: String): JsonArray

    @GET("https://api.litres.ru/foundation/api/search?types=text_book&limit=60")
    suspend fun litres(@Query("q") query: String): LitresResponse

    @GET("https://openlibrary.org/search.json")
    suspend fun books(
        @Query("title") title: String, @Query("lang") lang: String,
        @Query("fields") fields: String = "key,title,author_name,first_publish_year,cover_i",
        @Query("limit") limit: Int = 12
    ): Books

    @GET
    suspend fun pages(@Url endpoint: String, @QueryMap parameters: Map<String, String>): WikiResult

    @GET("https://www.wikidata.org/w/api.php?action=wbgetentities&format=json&formatversion=2")
    suspend fun entities(
        @Query("ids") ids: String, @Query("props") props: String,
        @Query("languages") languages: String? = null,
        @Query("sitefilter") site: String? = null
    ): JsonObject
}

internal val catalogHttp by lazy {
    OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS)
        .connectTimeout(6, TimeUnit.SECONDS).followSslRedirects(false)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder()
                .header("User-Agent", "INDEX_IT/1.6 (https://github.com/marusikko/INDEX_IT)").build())
        }.build()
}

private val russian = Regex("[А-Яа-яЁё]")
private val yearPattern = Regex("""\b(?:1[5-9]|20)\d{2}\b""")
private val mediaTypes = mapOf(
    Kind.GAME to Regex("""\bvideo game\b|\bcomputer game\b|videospiel|videojuego|videogame|jogo eletrônico|jeu vidéo|ゲーム|电子游戏|電子遊戲|遊戲|видеоигр|компьютерн[а-яё]* игр|игра \d{4}|\(игра[,)]""", RegexOption.IGNORE_CASE),
    Kind.MOVIE to Regex("""\bfilm\b|\bmovie\b|película|filme|spielfilm|映画|电影|電影|телесериал|сериал|tv series|television series|serie de televisión|série télévisée|fernsehserie|série de televisão|ドラマ|电视剧|фильм|кинокартин""", RegexOption.IGNORE_CASE),
    Kind.BOOK to Regex("""\b(novel|book|novella)\b|novela|livro|libro|roman|livre|buch|小説|小说|小說|書籍|роман|повесть|книга""", RegexOption.IGNORE_CASE)
)
private val unrelated = Regex("""soundtrack|film series|video game series|franchise|filmography|disambiguation|based on the .*film|саундтрек|серия игр|серия компьютерных игр|значения\)|франшиза|фильмография|по мотивам фильма""", RegexOption.IGNORE_CASE)
private fun Page.toItem(kind: Kind): CatalogItem? {
    val id = pageprops?.wikibase_item?.takeIf { it.matches(Regex("Q[0-9]+")) } ?: return null
    val suffix = title.substringAfterLast(" (", "")
    val hints = "($suffix) $description"
    val type = mediaTypes[kind]
    if (type != null && (unrelated.containsMatchIn(hints) || !type.containsMatchIn(hints))) return null
    val name = if (type?.containsMatchIn("($suffix)") == true) title.substringBeforeLast(" (") else title
    val photo = thumbnail?.source?.takeIf { it.startsWith("https://upload.wikimedia.org/") }
    return CatalogItem(id, name, yearPattern.find(hints)?.value?.toIntOrNull(), photo)
}

internal fun steamYear(root: JsonObject, id: Long): Int? {
    val date = root[id.toString()]?.jsonObject?.get("data")?.jsonObject
        ?.get("release_date")?.jsonObject?.get("date")?.jsonPrimitive?.content ?: return null
    return yearPattern.find(date)?.value?.toIntOrNull()
}

internal fun matchSteamYears(items: List<CatalogItem>): List<CatalogItem> {
    fun key(title: String) = titleKey(title.replace("™","").replace("®",""))
    val years = items.filter { it.year != null && !it.id.startsWith("steam:") }
        .groupBy { key(it.title) }
    return items.map { item ->
        if (!item.id.startsWith("steam:") || item.year != null) item
        else item.copy(year = years[key(item.title)]?.mapNotNull { it.year }?.distinct()?.singleOrNull())
    }
}

object Catalog {
    private val api by lazy {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        Retrofit.Builder().baseUrl("https://openlibrary.org/").client(catalogHttp)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build().create(CatalogApi::class.java)
    }
    private val cache = LruCache<Pair<Kind, String>, List<CatalogItem>>(48)

    private val booksGate = Mutex()
    private var nextBookRequest = 0L

    suspend fun search(kind: Kind, input: String, locale: String = "en"): List<CatalogItem> = withContext(Dispatchers.IO) {
        val title = input.trim().take(160)
        val lang = when {
            russian.containsMatchIn(title) -> "ru"
            title.any { it in 'ぁ'..'ヿ' } -> "ja"
            title.any { it in '一'..'鿿' } -> if (locale == "ja") "ja" else "zh"
            locale in setOf("es", "fr", "pt", "de") -> locale
            else -> "en"
        }
        val key = kind to "$lang:" + title.lowercase()
        cache.get(key)?.let { return@withContext it }
        suspend fun lookup(): List<CatalogItem> {
            if (lang == "en" || lang == "ru") return wikipedia(kind, title, lang)
            val primary = optional { wikipedia(kind, title, lang) }.orEmpty()
            if (primary.isNotEmpty()) return primary
            return wikipedia(kind, title, "en")
        }
        fun url(base: String, key: String) = base.toHttpUrl().newBuilder().addQueryParameter(key,title).build().toString()
        suspend fun apple(entity: String) = appleItems(api.work(url("https://itunes.apple.com/search?entity=$entity&limit=8","term")),entity)
        val results = if (kind == Kind.BOOK) {
            val extras = async { withTimeoutOrNull(2700) { optional { apple("ebook") } } }
            val google = async { withTimeoutOrNull(2700) { optional { googleItems(api.work(url("https://www.googleapis.com/books/v1/volumes?maxResults=8","q"))) } } }
            val local = async { if (lang == "ru") kotlinx.coroutines.withTimeoutOrNull(5000) { optional { api.litres(titleKey(title)).items() } } else null }
            val wiki = async { kotlinx.coroutines.withTimeoutOrNull(3500) { optional { lookup() } } }
            val books = kotlinx.coroutines.withTimeoutOrNull(4000) { optional { bookSearch(title, lang) } }
            val editions = local.await()
            val pages = wiki.await()
            val groups = listOfNotNull(editions, books, extras.await(), google.await(), pages)
            check(groups.isNotEmpty())
            (0 until (groups.maxOfOrNull { it.size } ?: 0)).flatMap { i -> groups.mapNotNull { it.getOrNull(i) } }
                .let { rankResults(it,title) }
        } else if (kind == Kind.MOVIE) {
            val text = titleKey(title)
            suspend fun fetchScreen(base: String, path: String, provider: String): List<CatalogItem> {
                val url = base.toHttpUrl().newBuilder().addPathSegment(path).build()
                return screenItems(api.work(url.toString()), provider)
            }
            val calls: List<suspend () -> List<CatalogItem>> = listOf(
                { lookup() },
                { apple("tvSeason") },
                { apple("movie") },
                { withTimeoutOrNull(2200) { mazeItems(api.series(url("https://api.tvmaze.com/search/shows","q"))) }.orEmpty() },
                { fetchScreen("https://v3.sg.media-imdb.com/suggestion/x/", "$text.json", "IMDb") },
                { fetchScreen("https://v3-cinemeta.strem.io/catalog/movie/top/", "search=$text.json", "Cinemeta") },
                { fetchScreen("https://v3-cinemeta.strem.io/catalog/series/top/", "search=$text.json", "Cinemeta") }
            )
            val groups = calls.map { call -> async { withTimeoutOrNull(3500) { optional(call) } } }
                .awaitAll().filterNotNull()
            check(groups.isNotEmpty())
            combineScreens(groups, title)
        } else if (kind == Kind.GAME) {
            val language = mapOf("ru" to "russian", "es" to "spanish", "fr" to "french",
                "de" to "german", "pt" to "brazilian", "ja" to "japanese", "zh" to "schinese")[lang] ?: "english"
            val calls: List<suspend () -> List<CatalogItem>> = listOf(
                { steamItems(api.work(url("https://store.steampowered.com/api/storesearch/?l=$language&cc=us","term"))) },
                { gogItems(api.work(url("https://catalog.gog.com/v1/catalog?limit=10&productType=in:game","query"))) },
                { lookup() }
            )
            val groups = calls.map { call -> async { withTimeoutOrNull(3200) { optional(call) } } }
                .awaitAll().filterNotNull()
            check(groups.isNotEmpty())
            matchSteamYears((0 until (groups.maxOfOrNull { it.size } ?: 0)).flatMap { i -> groups.mapNotNull { it.getOrNull(i) } })
        } else lookup()
        rankResults(results, title).also { if (it.isNotEmpty()) cache.put(key, it) }
    }

    private suspend fun waitForBooks() {
        booksGate.withLock {
            delay((nextBookRequest - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0))
            nextBookRequest = android.os.SystemClock.elapsedRealtime() + 1050
        }
    }

    private suspend fun bookSearch(title: String, lang: String): List<CatalogItem> {
        waitForBooks()
        return api.books(title, lang).docs.filter { it.key.matches(Regex("/works/OL[0-9]+W")) }.map {
            val cover = it.cover_i?.takeIf { c -> c > 0 }?.let { id -> "https://covers.openlibrary.org/b/id/$id" }
            CatalogItem(it.key, it.title, it.first_publish_year?.takeIf { y -> y in 1..9999 },
                cover?.let { url -> "$url-L.jpg?default=false" },
                cover?.let { url -> "$url-S.jpg?default=false" },
                author = it.author_name?.take(3)?.joinToString()?.take(1024))
        }
    }

    private suspend fun wikipedia(kind: Kind, title: String, lang: String): List<CatalogItem> {
        val base = mapOf("action" to "query", "format" to "json", "formatversion" to "2",
            "prop" to "pageimages|description|pageprops", "ppprop" to "wikibase_item",
            "pilicense" to "any", "pithumbsize" to "500")
        suspend fun fetch(query: Map<String,String>): List<CatalogItem> {
            val r = api.pages("https://$lang.wikipedia.org/w/api.php", base + query)
            check(r.error == null)
            return r.query?.pages.orEmpty().sortedBy { it.index }.mapNotNull { it.toItem(kind) }
        }
        val hits = fetch(mapOf("generator" to "prefixsearch", "gpssearch" to title, "gpslimit" to "40",
            "redirects" to "1"))
        if (hits.any { it.title.equals(title, true) } || title.length < 3) {
            return hits.sortedByDescending { it.title.equals(title, true) }
        }
        val token = when (kind) {
            Kind.GAME -> if (lang == "ru") "игра" else "video game"
            Kind.MOVIE -> if (lang == "ru") "фильм" else "film"
            Kind.BOOK -> if (lang == "ru") "книга" else "book"
            Kind.CUSTOM -> ""
        }
        val plain = title.replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim()
        if (plain.length < 3) return hits
        val extra = optional { fetch(mapOf("generator" to "search", "gsrsearch" to "intitle:\"$plain\" $token", "gsrlimit" to "15")) }.orEmpty()
        return (hits + extra).sortedByDescending { it.title.equals(title, true) }
    }

    // Additional covers are requested only inside the gallery, never while typing a new entry.
    suspend fun alternatives(query: String, hits: List<CatalogItem>): List<CatalogItem> = withContext(Dispatchers.IO) {
        val first = hits.firstOrNull { it.id.startsWith("Q") || it.id.startsWith("/works/") } ?: return@withContext emptyList()
        optional {
            if (first.id.startsWith("/works/")) {
                waitForBooks()
                val work = api.work("${first.id}.json")
                work["covers"]?.jsonArray.orEmpty().mapNotNull { it.jsonPrimitive.longOrNull }
                    .filter { it > 0 }.distinct().take(8).map {
                        first.copy(image = "https://covers.openlibrary.org/b/id/$it-L.jpg?default=false")
                    }
            } else {
                val lang = if (russian.containsMatchIn(query)) "en" else "ru"
                val site = lang + "wiki"
                val ids = hits.filter { it.id.startsWith("Q") }.take(6).joinToString("|") { it.id }
                val entities = api.entities(ids, "sitelinks", site = site)["entities"]?.jsonObject
                val titles = entities?.values.orEmpty().mapNotNull {
                    val links = it.jsonObject["sitelinks"] as? JsonObject
                    links?.get(site)?.jsonObject?.get("title")?.jsonPrimitive?.content
                }
                if (titles.isEmpty()) return@optional emptyList()
                val pages = api.pages("https://$lang.wikipedia.org/w/api.php",
                    mapOf("action" to "query", "format" to "json", "formatversion" to "2",
                        "prop" to "pageimages|pageprops", "ppprop" to "wikibase_item",
                        "pilicense" to "any", "pithumbsize" to "500", "titles" to titles.joinToString("|")))
                pages.query?.pages.orEmpty().mapNotNull { page ->
                    val item = hits.find { it.id == page.pageprops?.wikibase_item } ?: return@mapNotNull null
                    val src = page.thumbnail?.source?.takeIf { it.startsWith("https://upload.wikimedia.org/") }
                        ?: return@mapNotNull null
                    item.copy(title = page.title.substringBeforeLast(" ("), image = src)
                }
            }
        }.orEmpty()
    }

    private suspend fun <T> optional(action: suspend () -> T): T? = try {
        action()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) { null }

    // Enrich only the selected item. A partial response must not prevent manual entry.
    suspend fun metadata(kind: Kind, hit: CatalogItem): CatalogItem = withContext(Dispatchers.IO) {
        if (kind == Kind.GAME && hit.id.startsWith("steam:")) {
            val id = hit.id.substringAfter(':').toLongOrNull() ?: return@withContext hit
            if (hit.year != null) return@withContext hit
            val year = withTimeoutOrNull(6000) { optional {
                steamYear(api.work("https://store.steampowered.com/api/appdetails?appids=$id&filters=release_date&l=english&cc=us"), id)
            } } ?: withTimeoutOrNull(3500) { optional {
                val name = hit.title.replace("™","").replace("®","")
                val wiki = wikipedia(kind, name, if (russian.containsMatchIn(name)) "ru" else "en")
                    .distinctBy { it.id }.singleOrNull { titleKey(it.title) == titleKey(name) }
                wiki?.year ?: wiki?.let { metadata(kind, it).year }
            } }
            return@withContext hit.copy(year = year)
        }
        if (!hit.id.startsWith("Q")) return@withContext hit
        val lang = if (russian.containsMatchIn(hit.title)) "ru" else "en"
        val claims = optional {
            api.entities(hit.id, "claims")["entities"]?.jsonObject?.get(hit.id)
                ?.jsonObject?.get("claims")?.jsonObject
        } ?: return@withContext hit
        fun values(property: String) = claims[property]?.jsonArray.orEmpty().mapNotNull { statement ->
            if (statement.jsonObject["rank"]?.jsonPrimitive?.content == "deprecated") null
            else statement.jsonObject["mainsnak"]?.jsonObject?.get("datavalue")
                ?.jsonObject?.get("value") as? JsonObject
        }
        fun ids(property: String) = values(property).mapNotNull { it["id"]?.jsonPrimitive?.content }.distinct()
        val year = values("P577").mapNotNull { it["time"]?.jsonPrimitive?.content?.removePrefix("+")
            ?.substringBefore("-")?.toIntOrNull()?.takeIf { y -> y in 1..9999 } }.minOrNull()
        val duration = values("P2047").firstNotNullOfOrNull {
            val amount = it["amount"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: return@firstNotNullOfOrNull null
            when (it["unit"]?.jsonPrimitive?.content?.substringAfterLast('/')) {
                "Q7727" -> amount.toInt()
                "Q11574" -> (amount / 60).toInt()
                "Q25235" -> (amount * 60).toInt()
                else -> null
            }?.takeIf { m -> m in 1..999999 }
        }
        val authors = ids(when (kind) {
            Kind.GAME -> "P178"
            Kind.MOVIE -> "P57"
            Kind.BOOK -> "P50"
            Kind.CUSTOM -> "P170"
        }).take(3)
        val genres = ids("P136").take(3)
        val systems = if (kind == Kind.GAME) ids("P400").take(14) else emptyList()
        val all = (authors + genres + systems).distinct()
        val entities = if (all.isEmpty()) null else optional {
            api.entities(all.joinToString("|"), "labels", "en|ru|mul")["entities"]?.jsonObject
        }
        fun names(ids: List<String>) = ids.mapNotNull { id ->
            val labels = entities?.get(id)?.jsonObject?.get("labels") as? JsonObject
            // Platform and studio names often have just a multilingual ("mul") label.
            (labels?.get(lang) ?: labels?.get("mul") ?: labels?.get("en") ?: labels?.get("ru"))
                ?.jsonObject?.get("value")?.jsonPrimitive?.content
        }.distinct()
        val by = names(authors).joinToString().take(1024).ifBlank { null }
        hit.copy(year = hit.year ?: year, minutes = duration.takeIf { kind == Kind.MOVIE },
            author = if (kind == Kind.BOOK) by else null, creator = by.takeIf { kind != Kind.BOOK },
            genres = names(genres).joinToString().take(1024).ifBlank { null }, platforms = names(systems).map { it.platformName() }.distinct())
    }
}
