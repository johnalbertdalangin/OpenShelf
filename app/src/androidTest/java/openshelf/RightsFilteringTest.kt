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
class RightsFilteringTest {
    private val cc = "https://creativecommons.org/licenses/by/4.0/"
    private val hash = "1234567890123456789012345678901234567890"
    private fun archive(license: String?, restricted: Boolean = false, privateFile: Boolean = false,
                        fileLicense: String? = null, checksum: String? = hash, format: String = "EPUB"): JSONObject {
        val meta = JSONObject().put("identifier", "sample").put("title", "Example")
        if (license != null) meta.put("licenseurl", license)
        if (restricted) meta.put("access-restricted-item", true)
        val file = JSONObject().put("name", "sample.epub").put("format", format)
        if (checksum != null) file.put("sha1", checksum)
        if (privateFile) file.put("private", "true")
        if (fileLicense != null) file.put("licenseurl", fileLicense)
        return JSONObject().put("metadata", meta).put("files", JSONArray().put(file))
    }
    @Test fun archiveRightsAreBoundToExactFile() = runBlocking {
        suspend fun resolve(data: JSONObject) = ArchiveCatalog { data }.resolve("sample").single()
        val valid = resolve(archive(cc))
        assertTrue(valid.canDownload); assertTrue(valid.canShare)
        for (data in listOf(archive(null), archive("All rights reserved"), archive(cc, fileLicense = "unknown"))) {
            val publicFile = resolve(data)
            assertTrue(publicFile.canDownload); assertFalse(publicFile.canShare)
            assertEquals("archive-public-file-v1", publicFile.rightsEvidence)
        }
        for (data in listOf(archive(cc, restricted = true), archive(cc, privateFile = true),
            archive(cc, format = "Encrypted EPUB"), archive(null).put("is_dark", true),
            archive(null).apply { getJSONObject("metadata").put("borrow-only", true) })) {
            val denied = resolve(data)
            assertFalse(denied.canDownload); assertFalse(denied.canShare)
            assertEquals("Example", denied.title)
            assertEquals("", denied.url)
        }
        val collectionPublic = resolve(archive(cc).apply { getJSONObject("metadata").put("collection", JSONArray().put("inlibrary")) })
        assertTrue(collectionPublic.canDownload); assertFalse(collectionPublic.canShare)
        val falseFlags = resolve(archive(null).apply {
            put("is_dark", 0)
            getJSONObject("metadata").put("access-restricted-item", "FALSE")
            getJSONArray("files").getJSONObject(0).put("private", "0").put("name", "Borrowed Time.epub")
        })
        assertTrue(falseFlags.canDownload); assertFalse(falseFlags.canShare)
        val noHash = resolve(archive(cc, checksum = null))
        assertTrue(noHash.canDownload); assertFalse(noHash.canShare)
        assertFalse(valid.copy(editionId = "different").canDownload)
        assertFalse(valid.copy(rightsEvidence = "", redistributable = true).canShare)
    }
    @Test fun archiveSearchUsesNoLicenseFilter() = runBlocking {
        val queries = mutableListOf<String>()
        val catalog = ArchiveCatalog { url ->
            if (url.contains("advancedsearch.php")) {
                queries.add(android.net.Uri.parse(url).getQueryParameter("q") ?: "")
                JSONObject().put("response", JSONObject().put("docs", JSONArray().put(JSONObject().put("identifier", "sample"))))
            } else archive(null)
        }
        assertTrue(catalog.page("mystery", SearchMode.CATEGORY, 1).first.single().canDownload)
        assertTrue(catalog.page("example", SearchMode.TITLE_OR_AUTHOR, 1).first.single().canDownload)
        assertEquals(2, queries.size)
        assertTrue(queries.none { it.contains("licenseurl", ignoreCase = true) || it.contains("format:", ignoreCase = true) })
    }
    @Test fun googleRequiresPhilippinePublicDomainAndExplicitFileAccess() = runBlocking {
        fun volume(country: String, publicDomain: Any, available: Any) = JSONObject()
            .put("id", "book").put("volumeInfo", JSONObject().put("title", "Example"))
            .put("accessInfo", JSONObject().put("country", country).put("publicDomain", publicDomain)
                .put("embeddable", true).put("viewability", "PARTIAL")
                .put("pdf", JSONObject().put("isAvailable", available)
                    .put("downloadLink", "https://books.google.com/books/download/example.pdf")))
        suspend fun lookup(item: JSONObject) = GoogleBooksCatalog(request = { _, _ -> item }).resolve("book")
        val allowed = lookup(volume("PH", true, true)).single()
        assertTrue(allowed.canDownload); assertFalse(allowed.canShare)
        assertTrue(lookup(volume("US", true, true)).isEmpty())
        assertTrue(lookup(volume("PH", false, true)).isEmpty())
        assertTrue(lookup(volume("PH", "true", true)).isEmpty())
        assertTrue(lookup(volume("PH", true, "true")).isEmpty())
        assertTrue(lookup(volume("PH", true, false)).isEmpty())
    }
    @Test fun oldCachedRightsAndGutenbergUsStatusDoNotGrantPermission() {
        val old = BookOffer("archive", "sample", "Example", "Author", "epub",
            "https://archive.org/download/sample/sample.epub", cc, redistributable = true, sourceSha1 = hash)
        assertFalse(old.canDownload); assertFalse(old.canShare)
        val gutenberg = localOffers.first { it.source == "gutendex" && it.editionId == "1342" }
        assertTrue(gutenberg.canDownload); assertFalse(gutenberg.canShare)
        assertFalse(gutenberg.copy(rightsEvidence = "").canDownload)
        assertFalse(gutenberg.copy(editionId = "123456").canDownload)
        val publisher = localOffers.first { it.source == "openstax" && it.editionId == "college-algebra-2e" }
        assertTrue(publisher.canDownload); assertTrue(publisher.canShare)
    }
}
