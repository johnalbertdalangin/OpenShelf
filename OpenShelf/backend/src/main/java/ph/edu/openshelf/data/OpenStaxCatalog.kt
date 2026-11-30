package ph.edu.openshelf.data

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Public publisher catalog. One bounded metadata request per refresh, not one per book. */
class OpenStaxCatalog(
    private val request: suspend (String) -> JSONObject = { catalogJson(it) },
    private val fallback: ReviewedCatalog = SelectedCatalogs.openStax
) : Catalog {
    override val name = "openstax"
    private val mutex = Mutex()
    private var snapshot: ReviewedCatalog? = null
    private var lastSuccess = 0L
    private var lastFailure = -300_000L
    @Volatile var usingFallback = false
        private set
    private suspend fun current(): ReviewedCatalog = mutex.withLock {
        val now = SystemClock.elapsedRealtime()
        snapshot?.let { if (now - lastSuccess < 30 * 60_000L) return@withLock it }
        if (now - lastFailure < 60_000L) return@withLock snapshot ?: fallback
        try {
            val entries = parse(request(ENDPOINT))
            if (entries.isEmpty()) throw CatalogUnavailable("empty or unsupported OpenStax catalog response")
            ReviewedCatalog(name, entries).also { snapshot = it; lastSuccess = SystemClock.elapsedRealtime(); usingFallback = false }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { lastFailure = SystemClock.elapsedRealtime(); usingFallback = true; snapshot ?: fallback }
    }
    override suspend fun search(query: String, mode: SearchMode) = current().match(query, mode)
    suspend fun resolve(id: String) = current().edition(id)

    internal fun parse(root: JSONObject): List<ReviewedCatalog.Entry> {
        val rows = root.optJSONArray("books") ?: root.optJSONArray("items")?.optJSONObject(0)?.optJSONArray("books")
            ?: return emptyList()
        val known = fallback.allOffers().associateBy { it.editionId }
        return buildList {
            for (i in 0 until minOf(rows.length(), 2000)) {
                val row = rows.optJSONObject(i) ?: continue
                val id = row.optString("slug")
                val title = row.optString("title").replace(Regex("<[^>]*>"), "").trim()
                val state = row.optString("book_state").lowercase()
                if (!id.matches(Regex("[a-z0-9-]{1,80}")) || title.isBlank() || state.contains("retir") || state.contains("coming") || state.contains("unpublish")) continue
                val url = row.optString("pdf_url").trim()
                val old = known[id]
                val author = old?.author ?: "OpenStax"
                val exactLicense = CatalogPolicy.openStaxLicense(id, "pdf", url)
                val offer = when {
                    exactLicense.isNotEmpty() -> BookOffer(name, id, title, author, "pdf", url, exactLicense, rightsEvidence = "openstax-reviewed-v1")
                    CatalogPolicy.openStaxPublicPdf(id, url) -> BookOffer(name, id, title, author, "pdf", url,
                        CatalogPolicy.OPENSTAX_PERSONAL, rightsEvidence = "openstax-publisher-pdf-v1")
                    else -> BookOffer(name, id, title, author, "pdf", "", "Publisher PDF unavailable")
                }
                val categories = buildList {
                    for (key in listOf("subjects", "subject_categories", "k12subject")) {
                        val values = row.optJSONArray(key) ?: continue
                        for (j in 0 until values.length()) add(values.optString(j))
                    }
                    add(title)
                }
                add(ReviewedCatalog.Entry(offer, categories))
            }
        }.distinctBy { it.offer.key }
    }
    companion object { const val ENDPOINT = "https://openstax.org/apps/cms/api/books/?format=json" }
}
