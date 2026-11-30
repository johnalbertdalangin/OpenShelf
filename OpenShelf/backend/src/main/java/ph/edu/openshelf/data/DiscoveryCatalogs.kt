package ph.edu.openshelf.data

import android.net.Uri
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

class OpenLibraryCatalog(private val archive: ArchiveCatalog) : Catalog {
    override val name = "openlibrary"
    override suspend fun search(query: String, mode: SearchMode): List<BookOffer> = coroutineScope {
        val term = if (mode == SearchMode.CATEGORY) "subject" else "q"
        val docs = catalogJson("https://openlibrary.org/search.json?$term=${Uri.encode(query)}&fields=ia&limit=30").getJSONArray("docs")
        val ids = linkedSetOf<String>()
        for (i in 0 until docs.length()) docs.getJSONObject(i).optJSONArray("ia")?.let {
            for (j in 0 until minOf(2,it.length())) ids.add(it.getString(j))
        }
        val gate = Semaphore(3)
        val results = ids.take(16).map { id -> async {
            try { gate.withPermit { archive.resolve(id) } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
        } }.awaitAll()
        check(results.isEmpty() || results.any { it != null })
        results.filterNotNull().flatten()
    }
}

data class BookDiscovery(val id: String, val title: String, val author: String, val embeddable: Boolean = false, val fullView: Boolean = false, val coverUrl: String? = null)
data class GoogleCatalogResult(val offers: List<BookOffer>, val discoveries: List<BookDiscovery>)

class GoogleBooksCatalog(
    private val headers: () -> Map<String, String> = { emptyMap() },
    private val requireKey: Boolean = false,
    private val request: suspend (String, Map<String, String>) -> JSONObject = ::catalogJson
) : Catalog {
    override val name = "googlebooks"
    private var blockedUntil = 0L
    private var blockedKey = ""
    private var blockedReason = ""
    private val gate = kotlinx.coroutines.sync.Mutex()
    private suspend fun fetch(url: String): JSONObject = gate.withLock {
        val credentials = headers()
        val key = credentials["X-Goog-Api-Key"].orEmpty()
        if (requireKey && key.isBlank()) throw CatalogUnavailable("API key not configured")
        if (key == blockedKey && android.os.SystemClock.elapsedRealtime() < blockedUntil)
            throw CatalogUnavailable(blockedReason)
        try { request(url, credentials) }
        catch (e: CatalogHttpError) {
            if (e.quota || e.status == 429 || e.status == 401 || e.status == 403) {
                blockedKey = key
                blockedUntil = android.os.SystemClock.elapsedRealtime() + if (e.quota || e.status == 429) 300_000L else 60_000L
                blockedReason = if (e.quota || e.status == 429) "request limit reached; cooling down" else "API key access denied"
            }
            throw e
        }
    }
    private fun offers(volume: JSONObject): List<BookOffer> {
        val info = volume.optJSONObject("volumeInfo") ?: return emptyList()
        val access = volume.optJSONObject("accessInfo") ?: return emptyList()
        if (access.opt("publicDomain") != true || access.optString("country") != "PH") return emptyList()
        val authors = info.optJSONArray("authors")
        return listOf("pdf","epub").mapNotNull { format ->
            val file = access.optJSONObject(format) ?: return@mapNotNull null
            if (file.opt("isAvailable") != true) return@mapNotNull null
            val url = file.optString("downloadLink")
            val secure = url.replaceFirst(Regex("^http://"),"https://")
            if (!isTrustedUrl(secure,setOf("books.google.com","books.googleusercontent.com"))) return@mapNotNull null
            BookOffer(name,volume.optString("id"),info.optString("title"),
                authors?.let { (0 until it.length()).joinToString { i -> it.optString(i) } }.orEmpty(),
                format,secure,"Public domain in PH · Google Books", rightsEvidence = "google-public-domain-PH-v1", previewAllowed = access.opt("embeddable") == true && access.optString("viewability") in setOf("ALL_PAGES", "PARTIAL"))
        }
    }
    suspend fun resolve(id: String) = offers(fetch("https://www.googleapis.com/books/v1/volumes/${Uri.encode(id)}"))
    override suspend fun search(query: String, mode: SearchMode): List<BookOffer> = searchAll(query, mode).offers
    suspend fun searchAll(query: String, mode: SearchMode): GoogleCatalogResult {
        val term = if (mode == SearchMode.CATEGORY) "subject:$query" else query
        val volumes = fetch("https://www.googleapis.com/books/v1/volumes?q=${Uri.encode(term)}&printType=books&maxResults=40")
        val items = volumes.optJSONArray("items") ?: return GoogleCatalogResult(emptyList(), emptyList())
        val downloadable = mutableListOf<BookOffer>()
        val discovery = mutableListOf<BookDiscovery>()
        for (i in 0 until items.length()) {
            val volume = items.optJSONObject(i) ?: continue
            val id = volume.optString("id")
            val info = volume.optJSONObject("volumeInfo") ?: continue
            val title = info.optString("title").trim()
            if (title.isBlank() || !id.matches(Regex("[A-Za-z0-9_-]{1,100}"))) continue
            val found = offers(volume)
            downloadable.addAll(found)
            if (found.isEmpty()) {
                val authors = info.optJSONArray("authors")
                val access = volume.optJSONObject("accessInfo")
                discovery.add(BookDiscovery(id, title, authors?.let { (0 until it.length()).joinToString { j -> it.optString(j) } }.orEmpty(),
                    embeddable = access?.opt("embeddable") == true && access?.optString("viewability") in setOf("ALL_PAGES", "PARTIAL"),
                    fullView = access?.optString("viewability") == "ALL_PAGES",
                    coverUrl = info.optJSONObject("imageLinks")?.optString("thumbnail")
                        ?.replaceFirst(Regex("^http://"), "https://")
                        ?.takeIf { isTrustedUrl(it, setOf("books.google.com", "books.googleusercontent.com")) }))
            }
        }
        return GoogleCatalogResult(downloadable, discovery.distinctBy { it.id })
    }
}
