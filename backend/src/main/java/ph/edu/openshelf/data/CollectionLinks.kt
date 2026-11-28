package ph.edu.openshelf.data

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

data class BookReference(val source: String, val editionId: String)
data class CollectionPreview(val name: String, val books: List<BookReference>)

object CollectionLinks {
    private const val PREFIX = "openshelf://collection/"
    private const val FLAGS = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP

    fun encode(preview: CollectionPreview): String {
        validate(preview)
        val items = JSONArray()
        preview.books.distinct().forEach {
            items.put(JSONArray().put(it.source).put(it.editionId))
        }
        val payload = JSONObject().put("name", preview.name).put("books", items).toString()
        val bytes = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(bytes).use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        return PREFIX + "v2/" + Base64.encodeToString(bytes.toByteArray(), FLAGS)
    }

    fun decode(link: String, approvedSources: Set<String>): CollectionPreview {
        require(link.startsWith(PREFIX) && link.length <= 8192) { "Unsupported collection link." }
        val path = link.removePrefix(PREFIX)
        val version = path.substringBefore('/')
        require(version in setOf("v1","v2"))
        val encoded = path.substringAfter('/')
        require(encoded.matches(Regex("[a-zA-Z0-9_-]+")))
        val bytes = Base64.decode(encoded, FLAGS)
        val payload = if (version == "v1") bytes.toString(Charsets.UTF_8) else {
            java.util.zip.GZIPInputStream(bytes.inputStream()).use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(512)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(out.size() + n <= 8192)
                    out.write(buffer,0,n)
                }
                out.toString("UTF-8")
            }
        }
        val json = JSONObject(payload)
        val items = json.getJSONArray("books")
        require(items.length() in 1..30) { "Unsupported collection size." }
        val preview = CollectionPreview(json.getString("name"), List(items.length()) { index ->
            val item = items.getJSONArray(index)
            require(item.length() == 2)
            BookReference(item.getString(0), item.getString(1))
        })
        validate(preview)
        require(preview.books.all { it.source in approvedSources }) { "Unknown book source." }
        return preview.copy(books = preview.books.distinct())
    }

    private fun validate(preview: CollectionPreview) {
        require(preview.name.isNotBlank() && preview.name.length <= 80)
        require(preview.books.size in 1..30)
        require(preview.books.all {
            it.source.matches(Regex("[a-zA-Z0-9_-]{1,30}")) &&
                it.editionId.matches(Regex("[a-zA-Z0-9_./-]{1,80}"))
        })
    }
}
