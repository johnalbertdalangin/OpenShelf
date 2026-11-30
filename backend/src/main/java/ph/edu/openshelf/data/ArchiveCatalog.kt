package ph.edu.openshelf.data

import android.net.Uri
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

internal suspend fun catalogJson(url: String, headers: Map<String, String> = emptyMap()): JSONObject {
    // Only retry the public Gutendex endpoint, and only for transient failures.
    val retry = URL(url).host == "gutendex.com"
    return catalogRetry(retry) { catalogJsonOnce(url, headers) }
}

private suspend fun catalogJsonOnce(url: String, headers: Map<String, String>, redirects: Int = 0): JSONObject = withContext(Dispatchers.IO) {
        val client = URL(url).openConnection() as HttpsURLConnection
        client.setRequestProperty("Accept", "application/json")
        client.setRequestProperty("User-Agent", "OpenShelf/1.9.2 (Android)")
        headers.forEach { (key, value) -> client.setRequestProperty(key, value) }
        client.connectTimeout = 15000
        client.readTimeout = 30000
        client.instanceFollowRedirects = false
        try {
            val status = client.responseCode
            if (status in 300..399 && client.url.host == "openstax.org" && redirects < 3) {
                val location = client.getHeaderField("Location") ?: throw CatalogHttpError(status)
                val target = URL(client.url, location).toString()
                if (!isTrustedUrl(target, setOf("openstax.org")) || !URL(target).path.startsWith("/apps/cms/api/")) throw CatalogHttpError(status)
                return@withContext catalogJsonOnce(target, headers, redirects + 1)
            }
            if (status != 200) {
                val quota = if (status == 403 && client.url.host == "www.googleapis.com") {
                    client.errorStream?.bufferedReader()?.use {
                        val buffer = CharArray(4096)
                        val count = it.read(buffer)
                        count > 0 && Regex("quotaExceeded|dailyLimitExceeded|rateLimitExceeded", RegexOption.IGNORE_CASE)
                            .containsMatchIn(String(buffer, 0, count))
                    } ?: false
                } else false
                throw CatalogHttpError(status, quota)
            }
            val body = client.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(8192)
                buildString {
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = reader.read(buffer)
                        if (count < 0) break
                        require(length + count <= 2_000_000)
                        append(buffer, 0, count)
                    }
                }
            }
            JSONObject(body)
        } finally { client.disconnect() }
    }

class ArchiveCatalog(private val request: suspend (String) -> JSONObject = { catalogJson(it) }) : Catalog {
    override val name = "archive"
    private val validId = Regex("[A-Za-z0-9_.-]{1,80}")

    suspend fun resolve(id: String): List<BookOffer> {
        if (!validId.matches(id) || id == "." || id == "..") return emptyList()
        val data = request("https://archive.org/metadata/$id")
        val meta = data.optJSONObject("metadata") ?: return emptyList()
        val license = meta.optString("licenseurl")
        if (meta.optString("identifier") != id) return emptyList()
        fun restrictedFlag(row: JSONObject, key: String) =
            ArchiveAccess.isRestrictedFlag(row.opt(key)?.takeUnless { it == JSONObject.NULL })
        val accessFlags = listOf("access-restricted-item", "restricted", "private", "is_dark", "nodownload", "no-download", "download-restricted", "borrow-only", "borrow_only")
        // Collection membership is descriptive, not a file-level access decision.
        val restricted = accessFlags.any { restrictedFlag(meta, it) || restrictedFlag(data, it) }
        // Public file access and redistribution rights are distinct. Do not require a license
        // for ordinary access to an unrestricted file exposed by Archive's own metadata.
        // Keep previous lending-collection safeguards for redistribution, not downloading.
        val lendingCollection = Regex("(^|[^a-z])(inlibrary|printdisabled|lendinglibrary)([^a-z]|$)", RegexOption.IGNORE_CASE)
            .containsMatchIn(meta.optString("collection"))
        val itemLicensed = !lendingCollection && CatalogPolicy.grantsCopy(license) &&
            meta.optString("rights").let { it.isBlank() || it.equals(license, true) }
        val files = data.optJSONArray("files") ?: return emptyList()
        return buildList<BookOffer> {
            for (i in 0 until files.length()) {
                val f = files.getJSONObject(i)
                val filename = f.optString("name")
                val fmt = filename.substringAfterLast('.').lowercase()
                if (fmt !in setOf("epub", "pdf") || filename.contains('/') || filename.contains('\\')) continue
                val encrypted = ArchiveAccess.isProtectedFile(f.optString("format"), filename)
                val approved = !restricted && !encrypted &&
                    accessFlags.none { restrictedFlag(f, it) }
                val licensed = approved && itemLicensed && !filename.contains("borrow", ignoreCase = true) &&
                    (!f.has("licenseurl") || f.optString("licenseurl") == license) &&
                    (!f.has("rights") || f.optString("rights") == license)
                val offer = BookOffer(name, id, meta.optString("title", id), meta.optString("creator", "Unknown author"),
                    fmt, if (approved) "https://archive.org/download/$id/${Uri.encode(filename)}" else "",
                    when {
                        licensed -> license
                        approved -> "Public file access · Copyright / redistribution rights not verified"
                        else -> "Download unavailable · Source access restricted"
                    }, f.optString("size").toLongOrNull(),
                    sourceSha1 = f.optString("sha1").takeIf { it.matches(Regex("[0-9a-fA-F]{40}")) },
                    rightsEvidence = when {
                        licensed -> "archive-license-v1"
                        approved -> "archive-public-file-v1"
                        else -> ""
                    })
                val previous = indexOfFirst { it.format == fmt }
                if (previous < 0) add(offer)
                else if ((!get(previous).canDownload && offer.canDownload) || (!get(previous).canShare && offer.canShare)) set(previous, offer)
            }
        }
    }

    override suspend fun search(query: String, mode: SearchMode) = page(query, mode, 1).first

    suspend fun page(query: String, mode: SearchMode, number: Int): Pair<List<BookOffer>, Boolean> = coroutineScope {
        require(number >= 1)
        val limit = 40
        val gate = Semaphore(4)
        val words = Regex("[\\p{L}\\p{N}]+").findAll(query).map { it.value }.take(10).toList()
        if (words.isEmpty()) return@coroutineScope emptyList<BookOffer>() to false
        val fields = if (mode == SearchMode.CATEGORY) listOf("subject") else listOf("title", "creator")
        val terms = words.joinToString(" AND ") { word -> fields.joinToString(" OR ", "(", ")") { field -> "$field:\"$word\"" } }
        val filter = "mediatype:texts AND ($terms)"
        suspend fun ids(queryFilter: String, rows: Int): List<String> {
            val docs = request("https://archive.org/advancedsearch.php?q=${Uri.encode(queryFilter)}&fl[]=identifier&rows=$rows&page=$number&sort[]=downloads%20desc&sort[]=identifier%20asc&output=json")
                .getJSONObject("response").getJSONArray("docs")
            return (0 until docs.length()).map { docs.getJSONObject(it).getString("identifier") }
        }
        // No license or indexed-format clause. Inspect actual files in item metadata.
        val matchedIds = ids(filter, limit)
        val responses = matchedIds.distinct().map { id ->
            async {
                try {
                    gate.withPermit { resolve(id) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
        }.awaitAll()
        check(responses.isEmpty() || responses.any { it != null }) { "Archive metadata unavailable." }
        responses.filterNotNull().flatten() to (matchedIds.size == limit)
    }
}
