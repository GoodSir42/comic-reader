package eu.kutscheid.comicreader.reader

import eu.kutscheid.comicreader.data.BookSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenClassTest {
    @Test
    fun boundaries() = assertEquals(
        listOf(ScreenClass.SMALL, ScreenClass.MEDIUM, ScreenClass.MEDIUM, ScreenClass.LARGE),
        listOf(599, 600, 899, 900).map(ScreenClass::of),
    )

    @Test
    fun scrollingOnlyAppliesToMediumScreens() {
        val settings = BookSettings().withMode(ScreenClass.MEDIUM, ViewMode.SCROLL)
        assertEquals(ViewMode.PANELS, settings.mode(ScreenClass.SMALL))
        assertEquals(ViewMode.SCROLL, settings.mode(ScreenClass.MEDIUM))
        assertEquals(ViewMode.PAGE, settings.mode(ScreenClass.LARGE))
    }
}
