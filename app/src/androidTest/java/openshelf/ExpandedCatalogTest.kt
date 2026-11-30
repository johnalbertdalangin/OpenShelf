package openshelf

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import ph.edu.openshelf.data.*

@RunWith(AndroidJUnit4::class)
class ExpandedCatalogTest {
    @Test fun publisherCatalogLoadsNewPdfAndRejectsUntrustedFiles() = runBlocking {
        fun row(slug: String, url: String, state: String = "live") = JSONObject()
            .put("slug", slug).put("title", "Science $slug").put("pdf_url", url)
            .put("book_state", state).put("subjects", JSONArray().put("Science"))
        val pdf = "https://assets.openstax.org/oscms-prodcms/media/documents/Example.pdf"
        var calls = 0
        val catalog = OpenStaxCatalog(request = {
            assertEquals(OpenStaxCatalog.ENDPOINT, it); calls++
            JSONObject().put("books", JSONArray().put(row("new-edition", pdf))
                .put(row("wrong-host", "https://assets.openstax.org.example.com/Example.pdf"))
                .put(row("retired-edition", pdf, "retired")))
        })
        val results = catalog.search("Science", SearchMode.CATEGORY)
        assertEquals(2, results.size)
        val newBook = results.first { it.editionId == "new-edition" }
        assertTrue(newBook.canDownload)
        assertFalse(newBook.canShare)
        assertFalse(results.first { it.editionId == "wrong-host" }.canDownload)
        assertEquals(newBook, catalog.resolve("new-edition").single())
        assertEquals(1, calls)
        val offline = OpenStaxCatalog(request = { throw java.io.IOException("offline") })
        assertTrue(offline.search("Biology", SearchMode.TITLE_OR_AUTHOR).single().canDownload)
        assertTrue(offline.usingFallback)
    }

    @Test fun classicApprovalIsEditionSpecificAndDoesNotGrantSharing() {
        val url = "https://www.gutenberg.org/ebooks/1342.epub.images"
        val classic = reviewedGutenbergOffer("1342", "Pride and Prejudice", "Jane Austen", url, true)
        assertTrue(classic.canDownload)
        assertFalse(classic.canShare)
        assertFalse(classic.copy(editionId = "99999").canDownload)
        assertFalse(reviewedGutenbergOffer("1342", "Pride and Prejudice", "Jane Austen", url, false).canDownload)
        assertEquals(8, SelectedCatalogs.standardEbooks.allOffers().size)
        val emma = SelectedCatalogs.standardEbooks.edition("jane-austen/emma").single()
        assertTrue(emma.canDownload)
        assertTrue(emma.url.endsWith(".epub?source=download"))
        assertFalse(emma.canShare)
    }
}
