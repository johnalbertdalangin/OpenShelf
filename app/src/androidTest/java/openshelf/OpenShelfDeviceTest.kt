package openshelf

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import ph.edu.openshelf.data.*

@RunWith(AndroidJUnit4::class)
class OpenShelfDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun homeSearchAndBookDetails() {
        compose.waitUntil(30000) { compose.onAllNodesWithText("Your library is empty. Search for a book to download.").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Search books, authors, subjects").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("College Algebra")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.waitUntil(30000) { compose.onAllNodesWithText("College Algebra 2e").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("College Algebra 2e").performClick()
        compose.onNodeWithText("Download PDF").assertExists()
    }

    @Test fun collectionLinkRoundtripAndUnknownProviderDenied() {
        val list = CollectionPreview("Class readings",listOf(BookReference("archive","example")))
        val link = CollectionLinks.encode(list)
        Assert.assertEquals(list,CollectionLinks.decode(link,setOf("archive")))
        Assert.assertTrue(runCatching { CollectionLinks.decode(link,setOf("gutendex")) }.isFailure)
        Assert.assertTrue(runCatching { CollectionLinks.decode(link+"!",setOf("archive")) }.isFailure)
    }

    @Test fun bundledSearchMatchesPartialTitlesAuthorsAndSubjects() {
        Assert.assertEquals("345", localSearch("drac", SearchMode.TITLE_OR_AUTHOR).first { it.source == "gutendex" }.editionId)
        Assert.assertEquals("98", localSearch("dickens cities", SearchMode.TITLE_OR_AUTHOR).single().editionId)
        Assert.assertEquals("345", localSearch("horror", SearchMode.CATEGORY).first { it.editionId == "345" }.editionId)
        Assert.assertTrue(localSearch("dracula", SearchMode.CATEGORY).isEmpty())
    }

    @Test fun roomReopenAndCascade() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "qa-${java.util.UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(ctx,LibraryDatabase::class.java,name).build()
        try {
            val first = open()
            val id = try {
                val db = first
                val dao = db.library()
                val collection = dao.createCollection(ReadingCollection(name="My books"))
                dao.addToCollection(CollectionItem(collection,"archive","book"))
                dao.saveProgress(ReadingProgress("archive:book:epub","3"))
                collection
            } finally { first.close() }
            val db = open()
            try {
                val dao = db.library()
                Assert.assertEquals(1,dao.collectionItems(id).size)
                dao.deleteCollection(id)
                Assert.assertTrue(dao.collectionItems(id).isEmpty())
                Assert.assertEquals("3",dao.progress("archive:book:epub")?.locator)
            } finally { db.close() }
        } finally { ctx.deleteDatabase(name) }
    }
}
