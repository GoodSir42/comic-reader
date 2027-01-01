package eu.kutscheid.comicreader.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class FitPanelTest {
    private val portrait = Size(1000f, 2000f)
    private val belowCamera = Rect(0f, 100f, 1000f, 2000f)

    /** Where [panel] ends up on screen. */
    private fun shown(panel: Rect, view: Size, clear: Rect): Rect {
        val [scale, corner] = fitPanel(panel, view, clear)
        return Rect(
            corner.x + panel.left * scale, corner.y + panel.top * scale,
            corner.x + panel.right * scale, corner.y + panel.bottom * scale,
        )
    }

    @Test
    fun usesTheWholeScreenWithoutCutout() {
        val full = Rect(0f, 0f, 1000f, 2000f)
        assertEquals(full, shown(Rect(100f, 200f, 200f, 400f), portrait, full))
    }

    @Test
    fun tallPanelEndsBelowTheCutout() {
        assertEquals(
            Rect(25f, 100f, 975f, 2000f),
            shown(Rect(100f, 200f, 200f, 400f), portrait, belowCamera),
        )
    }

    @Test
    fun panelAwayFromTheCutoutStaysCentred() {
        assertEquals(
            Rect(0f, 750f, 1000f, 1250f), shown(Rect(0f, 0f, 200f, 100f), portrait, belowCamera),
        )
    }

    @Test
    fun movesAsideOnlyAsFarAsNeeded() {
        // Centred, it would start at 50 and lie under the cutout.
        assertEquals(
            Rect(0f, 100f, 1000f, 2000f), shown(Rect(0f, 0f, 100f, 190f), portrait, belowCamera),
        )
        // Landscape with the camera on the left or on the right.
        val landscape = Size(2000f, 1000f)
        val wide = Rect(0f, 0f, 200f, 100f)
        assertEquals(
            Rect(100f, 25f, 2000f, 975f), shown(wide, landscape, Rect(100f, 0f, 2000f, 1000f)),
        )
        assertEquals(
            Rect(0f, 25f, 1900f, 975f), shown(wide, landscape, Rect(0f, 0f, 1900f, 1000f)),
        )
    }
}
