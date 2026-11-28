package ph.edu.openshelf.data

import java.net.URI
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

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
    val sourceSha1: String? = null
) {
    val key: String get() = "$source:$editionId:$format"
}

interface Catalog {
    val name: String
    suspend fun search(query: String, mode: SearchMode): List<BookOffer>
}

data class RightsApproval(val label: String, val redistributable: Boolean = false)

internal fun isTrustedUrl(url: String, hosts: Set<String>) = CatalogPolicy.trustedUrl(url, hosts)

class GutendexCatalog(
    private val approve: (editionId: String, format: String, url: String) -> RightsApproval?
) : Catalog {
    override val name = "gutendex"

    override suspend fun search(query: String, mode: SearchMode): List<BookOffer> {
        val parameter = if (mode == SearchMode.CATEGORY) "topic" else "search"
        return fetch(parameter, query)
    }

    suspend fun resolve(id: String): List<BookOffer> =
        if (id.matches(Regex("[1-9][0-9]{0,8}"))) fetch("ids", id) else emptyList()

    private suspend fun fetch(parameter: String, value: String): List<BookOffer> =
        withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(value, "UTF-8")
            val endpoint = URI("https://gutendex.com/books/?copyright=false&$parameter=$encoded").toURL()
            val connection = endpoint.openConnection() as HttpsURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 7000
            connection.readTimeout = 7000
            try {
                check(connection.responseCode == 200) { "HTTP ${connection.responseCode}" }
                val books = connection.inputStream.bufferedReader().use {
                    JSONObject(it.readText()).getJSONArray("results")
                }
                buildList {
                    for (index in 0 until books.length()) {
                        val book = books.getJSONObject(index)
                        if (book.opt("copyright") != false) continue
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
                            add(BookOffer(name, id, book.getString("title"), author, format,
                                url, approval.label, redistributable = approval.redistributable))
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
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

    fun match(query: String, mode: SearchMode): List<BookOffer> =
        entries.filter {
            when (mode) {
                SearchMode.CATEGORY -> CatalogPolicy.searchTermsMatch(query, it.categories.joinToString(" "))
                SearchMode.TITLE_OR_AUTHOR -> CatalogPolicy.searchTermsMatch(query, "${it.offer.title} ${it.offer.author}")
            }
        }.map { it.offer }

    override suspend fun search(query: String, mode: SearchMode): List<BookOffer> = match(query, mode)

}
