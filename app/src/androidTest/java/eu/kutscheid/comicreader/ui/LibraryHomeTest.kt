package eu.kutscheid.comicreader.ui

import android.net.Uri
import androidx.compose.foundation.layout.PaddingValues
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
import eu.kutscheid.comicreader.UiState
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
            UiState(recent = books),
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
}
