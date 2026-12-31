package eu.kutscheid.comicreader.reader

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavigatorTest {
    private fun navigator(
        mode: ViewMode, pages: Int, pairs: Boolean = false, wide: Set<Int> = emptySet(),
        panels: List<Int> = List(pages) { 1 },
    ) = Navigator(pages, mode, pairs, object : PageInfo {
        override suspend fun panelCount(page: Int) = panels[page]
        override suspend fun isWide(page: Int) = page in wide
    })

    private suspend fun Navigator.forward(): List<List<Int>> =
        walk(resolve(Position(0))) { next(it) }

    private suspend fun Navigator.backward(): List<List<Int>> =
        walk(resolve(Position(Int.MAX_VALUE))) { previous(it) }

    private suspend fun walk(start: Spread, step: suspend (Spread) -> Spread?): List<List<Int>> {
        val seen = mutableListOf<List<Int>>()
        var current: Spread? = start
        while (current != null) {
            check(seen.size < 100)
            seen += current.pages
            current = step(current)
        }
        return seen
    }

    @Test
    fun twoPagesAdvanceByOne() = runBlocking {
        val nav = navigator(ViewMode.TWO_PAGES, 4)
        val expected = listOf(listOf(0, 1), listOf(1, 2), listOf(2, 3))
        assertEquals(expected, nav.forward())
        assertEquals(expected.reversed(), nav.backward())
    }

    @Test
    fun twoPagesCanAdvanceInPairs() = runBlocking {
        val nav = navigator(ViewMode.TWO_PAGES, 5, pairs = true)
        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(3, 4)), nav.forward())
        assertEquals(listOf(listOf(3, 4), listOf(1, 2), listOf(0, 1)), nav.backward())
    }

    @Test
    fun widePageIsShownAlone() = runBlocking {
        val expected = listOf(listOf(0, 1), listOf(2), listOf(3, 4))
        for (pairs in listOf(false, true)) {
            val nav = navigator(ViewMode.TWO_PAGES, 5, pairs, wide = setOf(2))
            assertEquals(expected, nav.forward())
            assertEquals(expected.reversed(), nav.backward())
        }
    }

    @Test
    fun singlePageBook() = runBlocking {
        for (mode in ViewMode.entries) {
            assertEquals(listOf(listOf(0)), navigator(mode, 1).forward())
            assertEquals(listOf(listOf(0)), navigator(mode, 1).backward())
        }
    }

    @Test
    fun panelsContinueAcrossPages() = runBlocking {
        val nav = navigator(ViewMode.PANELS, 2, panels = listOf(2, 3))
        val second = nav.next(nav.resolve(Position(0)))!!
        assertEquals(Position(0, 1), second.position)
        val nextPage = nav.next(second)!!
        assertEquals(Position(1, 0), nextPage.position)
        assertEquals(Position(0, 1), nav.previous(nextPage)!!.position)
        assertNull(nav.next(nav.resolve(Position(1, 2))))
        assertNull(nav.previous(nav.resolve(Position(0))))
    }
}
