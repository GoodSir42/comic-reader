package eu.kutscheid.comicreader.ui

import android.net.Uri
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.data.Book
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LibraryHomeTest {
    @get:Rule
    val compose = createComposeRule()

    private val books = (1..5).map { Book("$it", Uri.parse("content://test/$it"), "Comic $it", 10) }
    private val opened = mutableListOf<Uri>()
    private val removed = mutableListOf<Book>()

    private fun show() = compose.setContent {
        Home(
            LibraryUiState(recent = books.map { ListedBook(it) }),
            LibraryActions(openBook = { opened += it }, removeBook = { removed += it }),
            PaddingValues(),
        )
    }

    private fun text(id: Int) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test
    fun tapOpensTheCurrentAndOtherComics() {
        show()
        compose.onNodeWithText(text(R.string.continue_reading)).assertIsDisplayed()
        for (book in books) {
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(book.title))
            compose.onNodeWithText(book.title).performClick()
        }
        assertEquals(books.map { it.uri }, opened)
    }

    @Test
    fun longPressOffersToRemove() {
        show()
        for (book in listOf(books[0], books[2])) {
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(book.title))
            compose.onNodeWithText(book.title).performTouchInput { longClick() }
            compose.onNodeWithText(text(R.string.remove)).performClick()
        }
        assertEquals(listOf(books[0], books[2]), removed)
        assertEquals(emptyList<Uri>(), opened)
    }

    @Test
    fun showsAnotherCurrentComicFromTheTop() {
        var state by mutableStateOf(LibraryUiState())
        compose.setContent { Home(state, LibraryActions(), PaddingValues()) }
        for (current in listOf(books[0], books[4])) {
            val recent = listOf(current) + (books - current)
            state = LibraryUiState(recent = recent.map { ListedBook(it) })
            compose.onNodeWithText(text(R.string.continue_reading)).assertIsDisplayed()
            compose.onNode(hasScrollToNodeAction())
                .performScrollToNode(hasText(recent.last().title))
        }
    }
}
