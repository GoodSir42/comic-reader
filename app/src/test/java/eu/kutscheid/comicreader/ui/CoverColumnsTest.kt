package eu.kutscheid.comicreader.ui

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Test

class CoverColumnsTest {
    /** Columns on a screen of [width] dp, less the edges. */
    private fun columns(width: Int, density: Float = 2f) = with(CoverColumns) {
        Density(density).calculateCrossAxisCellSizes(
            ((width - 32) * density).toInt(), (16 * density).toInt(),
        ).size
    }

    @Test
    fun twoColumnsOnPhones() {
        for (width in listOf(320, 360, 411, 480)) assertEquals("$width dp", 2, columns(width))
        assertEquals(2, columns(411, density = 3.5f))
    }

    @Test
    fun moreColumnsOnWiderScreens() {
        assertEquals(3, columns(600))
        assertEquals(4, columns(768))
        assertEquals(6, columns(1280))
    }
}
