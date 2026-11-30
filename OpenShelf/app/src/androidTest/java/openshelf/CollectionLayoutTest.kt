package openshelf

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CollectionLayoutTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private lateinit var state: S
    private val first = localOffers[0].copy(editionId = "collection-qa-1", title = "First collection book", author = "Jane Sample").displayBook()
    private val second = localOffers[0].copy(editionId = "collection-qa-2", title = "Second collection book", author = "Bram Sample").displayBook()

    private fun render(route: Route, members: List<Book> = emptyList()) {
        ui.setContent {
            val scope = rememberCoroutineScope()
            state = remember {
                S(ConnectedShelf.get(ui.activity), scope).apply {
                    downloadedBooks.addAll(listOf(first, second))
                    collections.add(ShelfCollection(1, "QA shelf", "", members.toMutableStateList()))
                    activeCollectionId = 1
                    goTab(if (route == Route.Library) Route.Library else Route.Collections)
                    if (route != Route.Library) go(Route.EditCol)
                    if (route == Route.AddColBooks) go(Route.AddColBooks)
                }
            }
            Screen(state)
        }
    }

    @Test fun libraryMenuAddsWithoutCopyingOrDeleting() {
        render(Route.Library)
        ui.onNodeWithContentDescription("Book options for ${first.title}").performClick()
        ui.onNodeWithText("Add to collection").performClick()
        ui.onNodeWithText("Add book here").performClick()
        ui.runOnIdle {
            assertEquals(listOf(first), state.collections.single().books.toList())
            assertEquals(2, state.downloadedBooks.size)
        }
    }

    @Test fun searchSelectionSurvivesChangingQueryAndSkipsMembers() {
        render(Route.AddColBooks)
        val search = ui.onNodeWithTag("collection-book-search")
        search.performTextInput("Jane")
        ui.onNodeWithText(first.title).assertExists()
        ui.onNodeWithText(second.title).assertDoesNotExist()
        ui.onNodeWithContentDescription("Select ${first.title}").performClick()
        search.performTextReplacement("Bram")
        ui.onNodeWithContentDescription("Select ${second.title}").performClick()
        ui.onNodeWithText("Add selected books (2)").performClick()
        ui.runOnIdle { assertEquals(setOf(first, second), state.activeCollection!!.books.toSet()) }
        ui.onNodeWithContentDescription("Add books to collection").performClick()
        ui.onNodeWithText("Add selected books (0)").assertIsNotEnabled()
    }

    @Test fun collectionUsesLibraryPreviewAndRemoveOnlyChangesMembership() {
        render(Route.EditCol, listOf(first))
        val key = first.offer!!.key
        ui.onNode(hasScrollAction() and hasScrollToIndexAction()).performScrollToKey("member-$key")
        ui.onNodeWithTag("library-card-$key", useUnmergedTree = true).assertExists()
        ui.onNodeWithContentDescription("Book options for ${first.title}").performClick()
        ui.onNodeWithText("Remove from collection").performClick()
        ui.runOnIdle {
            assertTrue(state.activeCollection!!.books.isEmpty())
            assertTrue(state.downloadedBooks.contains(first))
        }
    }
}
