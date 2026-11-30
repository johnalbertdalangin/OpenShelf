package ph.edu.openshelf.data

import org.json.JSONObject
import java.net.URLEncoder

enum class SearchMode { TITLE_OR_AUTHOR, CATEGORY }

data class BookOffer(
    val source: String,
    val editionId: String,
    val title: String,
    val author: String,
    val format: String,
    val url: String,
    val rights: String,
    val sizeBytes: Long? = null,
    val redistributable: Boolean = false,
    val sourceSha1: String? = null,
    val rightsEvidence: String = "",
    val previewAllowed: Boolean = false
) {
    val key: String get() = "$source:$editionId:$format"
    val canDownload: Boolean get() = CatalogPolicy.canDownload(source, editionId, format, url, rights, rightsEvidence, sourceSha1)
    val canShare: Boolean get() = CatalogPolicy.canShare(source, editionId, format, url, rights, rightsEvidence, sourceSha1)
}

/** Offline and live discovery share one edition-specific download policy. */
fun reviewedGutenbergOffer(id: String, title: String, author: String, url: String, publicDomain: Boolean): BookOffer {
    val approved = CatalogPolicy.reviewedGutenbergUrl(id)
    return if (publicDomain && approved.isNotEmpty() && GutenbergDownload.valid(id, url))
        BookOffer("gutendex", id, title, author, "epub", approved, CatalogPolicy.CLASSIC_RIGHTS,
            rightsEvidence = "gutenberg-reviewed-classic-v1")
    else BookOffer("gutendex", id, title, author, "epub", "", "Rights not verified · Project Gutenberg")
}

interface Catalog {
    val name: String
    suspend fun search(query: String, mode: SearchMode): List<BookOffer>
}

data class RightsApproval(val label: String, val redistributable: Boolean = false)

internal fun isTrustedUrl(url: String, hosts: Set<String>) = CatalogPolicy.trustedUrl(url, hosts)

class GutendexCatalog(
    private val request: suspend (String) -> JSONObject = { catalogJson(it) },
    private val approve: (editionId: String, format: String, url: String) -> RightsApproval?
) : Catalog {
    override val name = "gutendex"

    override suspend fun search(query: String, mode: SearchMode): List<BookOffer> {
        val parameter = if (mode == SearchMode.CATEGORY) "topic" else "search"
        return fetch(parameter, query)
    }

    suspend fun resolve(id: String): List<BookOffer> =
        if (id.matches(Regex("[1-9][0-9]{0,8}"))) fetch("ids", id) else emptyList()

    private suspend fun fetch(parameter: String, value: String): List<BookOffer> {
        val encoded = URLEncoder.encode(value, "UTF-8")
        val books = request("https://gutendex.com/books/?$parameter=$encoded").getJSONArray("results")
        return buildList {
            for (index in 0 until books.length()) {
                val book = books.getJSONObject(index)
                val number = book.optInt("id", -1)
                if (number <= 0) continue
                val id = number.toString()
                if (parameter == "ids" && id != value) continue
                val formats = book.getJSONObject("formats")
                val authors = book.getJSONArray("authors")
                val author = (0 until authors.length()).joinToString(", ") {
                    authors.getJSONObject(it).optString("name")
                }
                for ((mime, format) in listOf("application/epub+zip" to "epub", "application/pdf" to "pdf")) {
                    val url = formats.optString(mime)
                    if (!isTrustedUrl(url, setOf("www.gutenberg.org", "gutenberg.org"))) continue
                    val approval = approve(id, format, url) ?: continue
                    val title = book.getString("title")
                    if (format == "epub") add(reviewedGutenbergOffer(id, title, author, url, book.opt("copyright") == false))
                    else add(BookOffer(name, id, title, author, format, "", approval.label))
                }
            }
        }.distinctBy(BookOffer::key)
    }

}

class ReviewedCatalog(
    override val name: String,
    private val entries: List<Entry>
) : Catalog {
    data class Entry(val offer: BookOffer, val categories: List<String>)

    init {
        require(entries.all { it.offer.source == name })
    }

    fun allOffers(): List<BookOffer> = entries.map { it.offer }

    fun edition(id: String): List<BookOffer> = entries.map { it.offer }.filter { it.editionId == id }

    fun match(query: String, mode: SearchMode): List<BookOffer> =
        entries.filter {
            when (mode) {
                SearchMode.CATEGORY -> CatalogPolicy.searchTermsMatch(query, it.categories.joinToString(" "))
                SearchMode.TITLE_OR_AUTHOR -> CatalogPolicy.searchTermsMatch(query, "${it.offer.title} ${it.offer.author}")
            }
        }.map { it.offer }

    override suspend fun search(query: String, mode: SearchMode): List<BookOffer> = match(query, mode)

}
