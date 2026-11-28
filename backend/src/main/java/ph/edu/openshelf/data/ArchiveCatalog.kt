package ph.edu.openshelf.data

import android.net.Uri
import kotlinx.coroutines.*
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

class ArchiveCatalog : Catalog {
    override val name = "archive"
    private val validId = Regex("[A-Za-z0-9_.-]{1,80}")

    private suspend fun request(url: String): JSONObject = withContext(Dispatchers.IO) {
        val client = URL(url).openConnection() as HttpsURLConnection
        client.connectTimeout = 6000
        client.readTimeout = 8000
        client.instanceFollowRedirects = false
        try {
            check(client.responseCode == 200) { "Archive HTTP ${client.responseCode}" }
            val body = client.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(8192)
                buildString {
                    while (true) {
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

    suspend fun resolve(id: String): List<BookOffer> {
        if (!validId.matches(id) || id == "." || id == "..") return emptyList()
        val data = request("https://archive.org/metadata/$id")
        val meta = data.optJSONObject("metadata") ?: return emptyList()
        val license = meta.optString("licenseurl")
        if (!CatalogPolicy.recognizedLicense(license) || meta.optString("identifier") != id ||
            meta.optBoolean("access-restricted-item") || data.optBoolean("is_dark")) return emptyList()
        val files = data.optJSONArray("files") ?: return emptyList()
        return buildList<BookOffer> {
            for (i in 0 until files.length()) {
                val f = files.getJSONObject(i)
                val filename = f.optString("name")
                val fmt = filename.substringAfterLast('.').lowercase()
                if (fmt !in setOf("epub", "pdf") || filename.contains('/') ||
                    f.optBoolean("private") || any { it.format == fmt }) continue
                add(BookOffer(name, id, meta.optString("title", id), meta.optString("creator", "Unknown author"),
                    fmt, "https://archive.org/download/$id/${Uri.encode(filename)}", license,
                    f.optString("size").toLongOrNull(), true, f.optString("sha1").takeIf { it.matches(Regex("[0-9a-fA-F]{40}")) }))
            }
        }
    }

    override suspend fun search(query: String, mode: SearchMode): List<BookOffer> = coroutineScope {
        val words = Regex("[\\p{L}\\p{N}]+").findAll(query).map { it.value }.take(10).toList()
        if (words.isEmpty()) return@coroutineScope emptyList()
        val fields = if (mode == SearchMode.CATEGORY) listOf("subject") else listOf("title", "creator")
        val terms = fields.joinToString(" OR ") { field -> "$field:\"${words.joinToString(" ")}\"" }
        val filter = "mediatype:texts AND licenseurl:* AND ($terms) AND (format:PDF OR format:EPUB)"
        val docs = request("https://archive.org/advancedsearch.php?q=${Uri.encode(filter)}&fl[]=identifier&rows=6&output=json")
            .getJSONObject("response").getJSONArray("docs")
        val responses = (0 until docs.length()).map { index ->
            async {
                try {
                    resolve(docs.getJSONObject(index).getString("identifier"))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
        }.awaitAll()
        check(responses.isEmpty() || responses.any { it != null }) { "Archive metadata unavailable." }
        responses.filterNotNull().flatten()
    }
}
