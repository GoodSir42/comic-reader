package eu.kutscheid.comicreader.navigation

import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertEquals
import org.junit.Test

class NavigateTest {
    private val folder = FolderRoute("tree", "id", "Comics")

    private fun check(
        before: List<NavKey>, from: NavKey?, event: NavEvent, vararg after: NavKey,
    ) = assertEquals(after.toList(), before.toMutableList().apply { navigate(from, event) })

    @Test
    fun doubleTapOpensAScreenOnce() {
        val open = NavEvent.To(SettingsRoute)
        check(listOf(LibraryRoute), LibraryRoute, open, LibraryRoute, SettingsRoute)
        check(listOf(LibraryRoute, SettingsRoute), LibraryRoute, open, LibraryRoute, SettingsRoute)
    }

    @Test
    fun anotherBookReplacesTheOpenOne() {
        val open = NavEvent.OpenBook("b")
        check(listOf(LibraryRoute, folder), folder, open, LibraryRoute, folder, OpeningRoute("b"))
        for (current in listOf(ReaderRoute("a", 1), OpeningRoute("a"))) {
            check(
                listOf(LibraryRoute, folder, current),
                null,
                open,
                LibraryRoute,
                folder,
                OpeningRoute("b")
            )
        }
    }

    @Test
    fun theSameBookStaysOpen() {
        for (current in listOf(ReaderRoute("a", 1), OpeningRoute("a"))) {
            check(
                listOf(LibraryRoute, current),
                null,
                NavEvent.OpenBook("a"),
                LibraryRoute,
                current
            )
        }
    }

    @Test
    fun replacesTheSender() = check(
        listOf(LibraryRoute, OpeningRoute("a")), OpeningRoute("a"),
        NavEvent.Replace(ReaderRoute("a", 1)), LibraryRoute, ReaderRoute("a", 1),
    )

    @Test
    fun lateEventsLeaveOtherScreensAlone() {
        val book = OpeningRoute("a")
        check(listOf(LibraryRoute, folder, book), folder, NavEvent.Close(1), LibraryRoute, book)
        check(listOf(LibraryRoute, folder), book, NavEvent.Close(), LibraryRoute, folder)
        check(listOf(LibraryRoute), book, NavEvent.Replace(ReaderRoute("a", 1)), LibraryRoute)
    }
}
