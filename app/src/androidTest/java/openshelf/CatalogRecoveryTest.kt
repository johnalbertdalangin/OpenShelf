package openshelf

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject
import ph.edu.openshelf.data.*
import java.net.UnknownHostException

@RunWith(AndroidJUnit4::class)
class CatalogRecoveryTest {
    @Test fun failedGutendexSearchUsesBundledEditions() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = GutendexCatalog(request = { throw UnknownHostException() }) { _, _, _ -> null }
        val backend = OpenShelfBackend(context, listOf(source), setOf("www.gutenberg.org"))
        val response = backend.search("Persuasion Austen", SearchMode.TITLE_OR_AUTHOR)
        val book = response.books.first { it.editionId == "105" }
        assertEquals("Persuasion", book.title)
        assertEquals("epub", book.format)
        assertTrue(response.failedSources.single().contains("Gutendex offline catalog matches"))
        assertEquals(book.key, backend.resolve(BookReference("gutendex", "105")).single().key)
        assertTrue(backend.search("Psychology", SearchMode.CATEGORY).books.isNotEmpty())
        assertTrue(backend.search("zzzzzzzzzzz", SearchMode.TITLE_OR_AUTHOR).books.isEmpty())
    }

    @Test fun googleSearchAndLookupUseTheSameCredentials() = runBlocking {
        val headers = mapOf("X-Goog-Api-Key" to "test-key", "X-Android-Package" to "openshelf.app")
        val volume = JSONObject("""{"id":"book1","volumeInfo":{"title":"Example"},
            "accessInfo":{"publicDomain":true,"country":"PH",
            "pdf":{"downloadLink":"https://books.google.com/books/download/example.pdf"}}}""")
        val urls = mutableListOf<String>()
        val catalog = GoogleBooksCatalog({ headers }) { url, sent ->
            assertEquals(headers, sent)
            urls.add(url)
            if (url.contains("?")) JSONObject().put("items", org.json.JSONArray().put(volume))
            else volume
        }
        val offer = catalog.search("Example", SearchMode.TITLE_OR_AUTHOR).single()
        assertEquals(offer, catalog.resolve(offer.editionId).single())
        assertTrue(urls.first().startsWith("https://www.googleapis.com/books/v1/volumes?q=Example&"))
        assertEquals("https://www.googleapis.com/books/v1/volumes/book1", urls.last())
        assertTrue(urls.none { it.contains("test-key") })
    }

    @Test fun liveSearchUsesSimpleRequestAndChecksRights() = runBlocking {
        val item = """{"id":105,"title":"Persuasion","copyright":false,"authors":[],
            "formats":{"application/epub+zip":"https://www.gutenberg.org/ebooks/105.epub.images"}}"""
        val source = GutendexCatalog(request = { url ->
            assertEquals("https://gutendex.com/books/?search=Jane+Austen", url)
            JSONObject().put("results", org.json.JSONArray().put(JSONObject(item))
                .put(JSONObject(item).put("copyright", true))
                .put(JSONObject(item).put("copyright", JSONObject.NULL)))
        }) { _, _, _ -> RightsApproval("Public domain in the US") }
        assertEquals("105", source.search("Jane Austen", SearchMode.TITLE_OR_AUTHOR).single().editionId)
    }
    @Test fun googleDiscoveryDoesNotExposeUnapprovedDownloads() = runBlocking {
        val paid = JSONObject("""{"id":"paid1","volumeInfo":{"title":"Modern book"},"accessInfo":{"publicDomain":false,"pdf":{"downloadLink":"https://books.google.com/books/download/no.pdf"}}}""")
        val free = JSONObject("""{"id":"free1","volumeInfo":{"title":"Classic"},"accessInfo":{"publicDomain":true,"country":"PH","epub":{"downloadLink":"https://books.google.com/books/download/free.epub"}}}""")
        val catalog = GoogleBooksCatalog(request = { url, _ ->
            assertFalse(url.contains("filter=free-ebooks"))
            JSONObject().put("items", org.json.JSONArray().put(paid).put(free))
        })
        val result = catalog.searchAll("book", SearchMode.TITLE_OR_AUTHOR)
        assertEquals("free1", result.offers.single().editionId)
        assertEquals("paid1", result.discoveries.single().id)
    }

    @Test fun missingGoogleKeyDoesNotMakeNetworkRequest() = runBlocking {
        val catalog = GoogleBooksCatalog(requireKey = true, request = { _, _ -> error("Unexpected network request") })
        try { catalog.searchAll("Example", SearchMode.TITLE_OR_AUTHOR); fail("Expected missing key") }
        catch (e: java.io.IOException) { assertTrue(e.message.orEmpty().contains("API key not configured")) }
    }

    @Test fun successfulSourceSearchIsCached() = runBlocking {
        var requests = 0
        val source = object : Catalog {
            override val name = "test"
            override suspend fun search(query: String, mode: SearchMode): List<BookOffer> { requests++; return emptyList() }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val backend = OpenShelfBackend(context, listOf(source), emptySet())
        backend.search("cache-check", SearchMode.TITLE_OR_AUTHOR)
        backend.search("cache-check", SearchMode.TITLE_OR_AUTHOR)
        assertEquals(1, requests)
    }
}
