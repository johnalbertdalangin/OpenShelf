package openshelf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ph.edu.openshelf.data.*

@RunWith(AndroidJUnit4::class)
class ReaderAndLayoutTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val data get() = ConnectedShelf.get(ui.activity)
    private lateinit var state: S

    private fun render(narrow: Boolean = false, screen: @Composable (S) -> Unit) {
        ui.setContent {
            val scope = rememberCoroutineScope()
            state = remember { S(data, scope) }
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, if (narrow) 1.5f else 1f)) {
                Box(Modifier.width(if (narrow) 320.dp else 400.dp).fillMaxHeight()) { screen(state) }
            }
        }
    }

    @Test fun libraryCardsHaveConsistentGapsAndCompactActions() {
        val entries = (1..2).map { localOffers[0].copy(editionId = "layout-gap-$it", title = "Library sample $it", author = "Sample author") }
        render { s ->
            remember { s.downloadedBooks.addAll(entries.map { it.displayBook() }) }
            LibraryScreen(s)
        }
        val first = ui.onNodeWithTag("library-card-${entries[0].key}", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val second = ui.onNodeWithTag("library-card-${entries[1].key}", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(second.top - first.bottom >= 11.dp)
        assertEquals(first.left, second.left)
        assertEquals(first.right, second.right)
        assertTrue(first.left >= 12.dp)
        ui.onNodeWithText("Delete from library").assertDoesNotExist()
        ui.onNodeWithContentDescription("Book options for ${entries[0].title}").performClick()
        ui.onNodeWithText("Delete from library").performClick()
        ui.onNodeWithText("Delete from library?").assertIsDisplayed()
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithText("Delete from library?").assertDoesNotExist()
    }

    @Test fun libraryLongTitleAndPreviewAtLargeText() = withBook("epub", speechBook = true) { book, _ ->
        val longTitle = book.copy(title = "A very long book title with multiple words and a subtitle for a narrow screen")
        render(true) { s ->
            remember { s.downloadedBooks.add(longTitle.displayBook()) }
            LibraryScreen(s)
        }
        val excerpt = ui.onNodeWithTag("library-excerpt-${book.key}", useUnmergedTree = true)
        ui.waitUntil(30000) { ui.onAllNodesWithTag("library-excerpt-${book.key}", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val card = ui.onNodeWithTag("library-card-${book.key}", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val preview = excerpt.getUnclippedBoundsInRoot()
        assertTrue(preview.left >= card.left + 11.dp)
        assertTrue(preview.right <= card.right - 11.dp)
        assertTrue(preview.bottom - preview.top <= 65.dp)
        ui.onNodeWithContentDescription("Book options for ${longTitle.title}").assertExists()
    }

    @Test fun catalogScrollAndDoneAtNarrowWidth() {
        val entries = (1..70).map { localOffers[0].copy(editionId = "qa$it", title = "Test volume $it") }
        render(true) { s ->
            remember {
                s.register(entries)
                s.collections.add(ShelfCollection(1, "Reading list", "", mutableStateListOf()))
                s.activeCollectionId = 1
            }
            AddCollectionBooksScreen(s)
        }
        ui.onNodeWithText("Catalog").performClick()
        ui.onNodeWithText("Add selected books (0)").assertIsDisplayed()
        ui.onNode(hasScrollAction() and hasScrollToIndexAction()).performScrollToKey("catalog-${entries.last().key}")
        ui.onNodeWithText("Test volume 70").assertIsDisplayed()
        ui.onNodeWithText("Add selected books (0)").assertIsDisplayed()
    }

    @Test fun historyIsEditableAndMicHasItsOwnSpace() {
        val term = "history-regression-check"
        data.history.initialize(emptyList())
        data.history.add("TITLE_OR_AUTHOR:$term")
        try {
            render(true) { s -> SearchScreen(s) }
            ui.onNodeWithText(term).assertExists()
            val input = ui.onNode(hasSetTextAction())
            val mic = ui.onNodeWithContentDescription("Voice search")
            assertTrue(mic.getUnclippedBoundsInRoot().let { it.right - it.left >= 48.dp })
            assertTrue(input.getUnclippedBoundsInRoot().right <= mic.getUnclippedBoundsInRoot().left)
            ui.onNodeWithContentDescription("Options for $term").performClick()
            ui.onNodeWithText("Edit").performClick()
            ui.onNode(hasSetTextAction() and hasText(term)).performTextReplacement("Edited query")
            ui.onNodeWithText("Save").performClick()
            ui.onNodeWithText("Edited query").assertExists()
            ui.onNodeWithContentDescription("Options for Edited query").performClick()
            ui.onNodeWithText("Remove").performClick()
            ui.onNodeWithText("Edited query").assertDoesNotExist()
            input.performTextInput("Dracula")
            input.performImeAction()
            ui.onNode(hasScrollAction() and hasScrollToIndexAction()).performScrollToKey("gutendex:345:epub")
            ui.onNodeWithText("Bram Stoker").assertExists()
        } finally {
            data.history.remove("TITLE_OR_AUTHOR:$term")
            data.history.remove("TITLE_OR_AUTHOR:Edited query")
        }
    }

    @Test fun longSearchKeepsClearAndVoiceControlsVisible() {
        render(true) { s -> SearchScreen(s) }
        ui.onNodeWithContentDescription("Clear search").assertDoesNotExist()
        ui.onNodeWithText("Search by").assertExists()
        ui.onNodeWithText("Format").assertExists()
        val input = ui.onNode(hasSetTextAction())
        input.performTextInput("A very long title that should never push the microphone or clear button away")
        val clear = ui.onNodeWithContentDescription("Clear search")
        val mic = ui.onNodeWithContentDescription("Voice search")
        val cb = clear.getUnclippedBoundsInRoot()
        val mb = mic.getUnclippedBoundsInRoot()
        assertTrue(cb.right - cb.left >= 48.dp && cb.bottom - cb.top >= 48.dp)
        assertTrue(mb.right - mb.left >= 48.dp && mb.bottom - mb.top >= 48.dp)
        assertTrue(input.getUnclippedBoundsInRoot().right <= cb.left)
        assertTrue(cb.right <= mb.left)
        clear.performClick()
        clear.assertDoesNotExist()
    }

    @Test fun subjectBrowseHasItsOwnFormatFilter() {
        render { s ->
            remember { s.filter = "PDF"; s.browseSubject("Mystery") }
            BrowseScreen(s)
        }
        ui.onNodeWithText("Mystery").assertExists()
        ui.onNodeWithText("Format").assertExists()
        ui.onNodeWithText("Search by").assertDoesNotExist()
        ui.onNode(hasSetTextAction()).assertDoesNotExist()
        ui.runOnIdle { assertEquals("All", state.browseFilter); assertEquals("PDF", state.filter) }
        ui.onNodeWithText("EPUB").performClick()
        ui.runOnIdle { assertEquals("EPUB", state.browseFilter); assertEquals("PDF", state.filter) }
    }

    @Test fun settingsLastActionReachableAtLargeText() {
        render(true) { s -> SettingsScreen(s) }
        ui.onNodeWithText("Receive nearby books").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Reading").performScrollTo().assertIsDisplayed()
    }

    private fun sample(format: String, speechBook: Boolean = false): Pair<BookOffer, File> {
        val id = "reader-qa-" + java.util.UUID.randomUUID()
        val offer = BookOffer("archive", id, "Reader QA", "Test author", format,
            "https://archive.org/download/$id/sample.$format", "Test fixture", redistributable = true)
        val file = File.createTempFile("reader", ".$format", ui.activity.cacheDir)
        if (format == "pdf") {
            val doc = PdfDocument()
            try {
                for (n in 1..2) {
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(200, 300, n).create())
                    page.canvas.drawColor(Color.WHITE)
                    page.canvas.drawRect(10f, 10f, 120f, 130f, Paint().apply { color = Color.RED })
                    page.canvas.drawText("Page $n", 12f, 170f, Paint().apply { color = Color.BLACK })
                    doc.finishPage(page)
                }
                file.outputStream().use(doc::writeTo)
            } finally { doc.close() }
        } else {
            ZipOutputStream(file.outputStream()).use { zip ->
                fun entry(name: String, text: String) {
                    zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry()
                }
                entry("mimetype", "application/epub+zip")
                entry("META-INF/container.xml", "<container><rootfile full-path='OPS/book.opf'/></container>")
                val thirdItem = if (speechBook) "<item id='c' media-type='application/xhtml+xml' href='c.xhtml'/>" else ""
                val thirdRef = if (speechBook) "<itemref idref='c'/>" else ""
                entry("OPS/book.opf", "<package><manifest><item id='a' media-type='application/xhtml+xml' href='a.xhtml'/><item id='b' media-type='application/xhtml+xml' href='b.xhtml'/><item id='img' properties='cover-image' media-type='image/png' href='image.png'/>$thirdItem</manifest><spine><itemref idref='a'/><itemref idref='b'/>$thirdRef</spine></package>")
                val first = if (speechBook) "Read this sentence. ".repeat(30) else "First chapter."
                if (speechBook) entry("OPS/c.xhtml", "<body><p>End.</p></body>")
                entry("OPS/a.xhtml", "<body><p>$first</p><img src='image.png'/></body>")
                entry("OPS/b.xhtml", "<body><p>Second chapter.</p></body>")
                val image = Bitmap.createBitmap(60, 80, Bitmap.Config.ARGB_8888)
                image.eraseColor(Color.RED)
                zip.putNextEntry(ZipEntry("OPS/image.png"))
                image.compress(Bitmap.CompressFormat.PNG, 100, zip); zip.closeEntry()
            }
        }
        return offer to file
    }

    private fun withBook(format: String, speechBook: Boolean = false, check: (BookOffer, DownloadRecord) -> Unit) {
        val (book, staged) = sample(format, speechBook)
        val backend = data.backend
        try {
            runBlocking {
                backend.rememberBooks(listOf(book))
                // Local test fixture only: do not route fabricated metadata through production Nearby validation.
                backend.library.saveDownload(DownloadRecord(book.key, -1L, book.title, book.format,
                    staged.absolutePath, "ready", staged.length(), staged.length()))
                data.refresh()
            }
            val record = data.records.single { it.key == book.key }
            assertEquals("ready", record.status)
            check(book, record)
        } finally {
            runBlocking { backend.removeDownload(book.key); data.refresh() }
            staged.delete()
        }
    }

    @Test fun completedQueueCannotDeleteLibraryFileAndPdfPagesRender() = withBook("pdf") { book, record ->
        runBlocking { data.backend.removeDownload(book.key, queueJobId = record.systemId) }
        assertTrue(File(record.path).exists())
        val pixel = pdfPage(File(record.path), 0, 200).getPixel(50,50)
        assertTrue(Color.red(pixel) > 220 && Color.green(pixel) < 30)
        assertNotNull(bookThumbnail(record))
        render { s ->
            remember { s.register(listOf(book)); s.sel = book.displayBook(); s.readerControlsExpanded = false }
            if (s.cur == Route.Reader) ReaderScreen(s) else DownloadsScreen(s)
        }
        ui.onNodeWithText("No active downloads.").assertExists()
        ui.onNodeWithText(book.title).assertDoesNotExist()
        ui.runOnIdle { state.go(Route.Reader) }
        ui.waitUntil(30000) { ui.onAllNodesWithContentDescription("Page 1").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Next page").performClick()
        ui.waitUntil(30000) { ui.onAllNodesWithContentDescription("Page 2").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun readAloudFollowsManualTurnAndAdvancesToEnd() {
        val ready = java.util.concurrent.CountDownLatch(1)
        var engineStatus = android.speech.tts.TextToSpeech.ERROR
        val engine = android.speech.tts.TextToSpeech(ui.activity) { status -> engineStatus = status; ready.countDown() }
        val available = try {
            ready.await(20, java.util.concurrent.TimeUnit.SECONDS) &&
                engineStatus == android.speech.tts.TextToSpeech.SUCCESS &&
                engine.isLanguageAvailable(java.util.Locale.getDefault()) >= 0
        } finally { engine.shutdown() }
        org.junit.Assume.assumeTrue("No installed speech engine and voice for this locale", available)
        withBook("epub", speechBook = true) { book, _ ->
            render { s ->
                remember { s.sel = book.displayBook(); s.readerControlsExpanded = true }
                ReaderScreen(s)
            }
            ui.waitUntil(30000) { ui.onAllNodesWithText("Read aloud").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Read aloud").performScrollTo().performClick()
            ui.onNodeWithText("Stop reading").assertExists()
            ui.onNodeWithContentDescription("Next page").performClick()
            ui.waitUntil(45000) { ui.runOnIdle { state.page == 2 } }
            ui.waitUntil(30000) { ui.onAllNodesWithText("Stop reading").fetchSemanticsNodes().isEmpty() }
        }
    }

    @Test fun bookmarkQuickSaveAndJump() = withBook("epub") { book, _ ->
        try {
            render { s ->
                remember { s.sel = book.displayBook(); s.readerControlsExpanded = false }
                ReaderScreen(s)
            }
            ui.waitUntil(30000) { ui.onAllNodes(hasContentDescription("Save bookmark") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithContentDescription("Save bookmark").performClick()
            ui.waitUntil(30000) { ui.onAllNodesWithContentDescription("Remove bookmark").fetchSemanticsNodes().isNotEmpty() }
            assertEquals("Chapter 1", runBlocking { data.backend.library.bookmarks(book.key).single().label })
            ui.onNodeWithContentDescription("Next page").performClick()
            ui.onNodeWithContentDescription("Bookmarks (1)").performClick()
            ui.onNodeWithText("Chapter 1", substring = false).performClick()
            ui.waitUntil(30000) { ui.onAllNodesWithText("Chapter 1 of 2").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithContentDescription("Remove bookmark").performClick()
            ui.waitUntil(30000) { ui.onAllNodesWithContentDescription("Save bookmark").fetchSemanticsNodes().isNotEmpty() }
            assertTrue(runBlocking { data.backend.library.bookmarks(book.key).isEmpty() })
        } finally {
            runBlocking { data.backend.library.bookmarks(book.key).forEach { data.backend.library.deleteBookmark(it.id) } }
        }
    }

    private fun web(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) web(view.getChildAt(i))?.let { return it }
        return null
    }

    @Test fun epubTextSizeUpdatesAndChapterTurns() = withBook("epub") { book, record ->
        assertEquals(Color.RED, bookThumbnail(record)!!.getPixel(10,10))
        render { s ->
            remember { s.sel = book.displayBook(); s.readerControlsExpanded = false }
            ReaderScreen(s)
        }
        fun zoom() = ui.runOnIdle { web(ui.activity.window.decorView)?.settings?.textZoom ?: 0 }
        ui.waitUntil(30000) { zoom() > 0 }
        val old = zoom()
        ui.runOnIdle { state.size = 28 }
        ui.waitUntil(15000) { zoom() > old }
        ui.onNodeWithContentDescription("Next page").performClick()
        ui.onNodeWithText("Chapter 2 of 2").assertExists()
    }
}
