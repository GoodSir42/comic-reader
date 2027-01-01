package eu.kutscheid.comicreader.panels

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class PanelDetectorTest {
    private class Page(val w: Int = 600, val h: Int = 900, background: Int = 250) {
        private val random = Random(1)
        val gray = IntArray(w * h) { background + random.nextInt(-5, 6) }.also { a ->
            for (i in a.indices) a[i] = a[i].coerceIn(0, 255)
        }

        fun fill(b: Box, value: (Int, Int) -> Int) = apply {
            for (y in b.top until b.bottom) for (x in b.left until b.right) gray[y * w + x] =
                value(x, y)
        }

        /** Ink outline with paper-white inside, the hardest common case. */
        fun outlined(b: Box) = fill(b) { x, y ->
            val edge = x < b.left + 3 || x >= b.right - 3 || y < b.top + 3 || y >= b.bottom - 3
            if (edge) 10 else 250
        }

        fun art(b: Box) = fill(b) { _, _ -> random.nextInt(60, 200) }
        fun detect() = PanelDetector.detect(gray, w, h)
    }

    private fun assertBoxes(expected: List<Box>, actual: List<Box>, tolerance: Int = 8) {
        assertEquals("$actual", expected.size, actual.size)
        expected.zip(actual).forEach { [e, a] ->
            val off = listOf(e.left - a.left, e.top - a.top, e.right - a.right, e.bottom - a.bottom)
            assertTrue("expected $e but was $a", off.all { abs(it) <= tolerance })
            assertTrue("$a cuts into $e", a.union(e) == a)
        }
    }

    private val grid = listOf(
        Box(30, 30, 290, 300), Box(310, 30, 570, 300),
        Box(30, 320, 570, 580),
        Box(30, 600, 200, 870), Box(220, 600, 570, 870),
    )

    @Test
    fun findsOutlinedPanelsInReadingOrder() =
        assertBoxes(grid, Page().apply {
            grid.forEach {
                outlined(it)
                art(Box(it.left + 60, it.top + 60, it.left + 120, it.top + 140))
            }
        }.detect())

    @Test
    fun findsPanelsOnBlackPage() =
        assertBoxes(grid, Page(background = 5).apply { grid.forEach(::art) }.detect())

    @Test
    fun findsFullBleedPanels() {
        val panels = listOf(Box(0, 0, 600, 440), Box(0, 460, 290, 900), Box(310, 460, 600, 900))
        assertBoxes(panels, Page().apply { panels.forEach(::art) }.detect())
    }

    @Test
    fun flatArtAtPageEdgeIsNotTheGutter() {
        val panels = listOf(Box(0, 0, 600, 440), Box(0, 460, 290, 900), Box(310, 460, 600, 900))
        val page = Page()
        panels.forEach { p ->
            page.fill(p) { _, _ -> 100 }
            for (i in 0 until 3) {
                val x = p.left + 60 + i * 70
                page.fill(Box(x, p.top + 80 + i * 90, x + 60, p.top + 150 + i * 90)) { _, _ -> 200 }
            }
        }
        assertBoxes(panels, page.detect())
    }

    @Test
    fun readsStackBesideTallPanelBeforeMovingOn() {
        val panels = listOf(
            Box(30, 30, 290, 870), Box(310, 30, 570, 440), Box(310, 460, 570, 870),
        )
        assertBoxes(panels, Page().apply { panels.forEach(::art) }.detect())
    }

    @Test
    fun splitsPanelsJoinedByABubble() {
        val page = Page().apply {
            grid.forEach(::art)
            fill(Box(280, 100, 320, 125)) { _, _ -> 20 }
        }
        assertEquals(5, page.detect().size)
    }

    /** The dark strip touches the page's edges, so black is a candidate for the gutter. */
    @Test
    fun paddingAroundADarkPanelIsNotAPanel() {
        val strip = Box(0, 200, 600, 700)
        val page = Page().apply {
            fill(strip) { _, _ -> 10 }
            art(Box(200, 350, 400, 550))
        }
        assertBoxes(listOf(strip), page.detect())
    }

    @Test
    fun paddingAroundASmallDarkPanelIsNotAPanel() {
        val page = Page().apply {
            fill(Box(0, 350, 600, 550)) { _, _ -> 10 }
            art(Box(250, 400, 350, 500))
        }
        assertEquals(1, page.detect().size)
    }

    @Test
    fun skipsPanelsOfOneSolidColour() {
        for (colour in listOf(5, 120)) {
            val page = Page().apply {
                grid.forEach(::art)
                fill(grid[1]) { _, _ -> colour }
            }
            assertBoxes(grid - grid[1], page.detect())
        }
        val outlined = Page().apply {
            grid.forEach(::art)
            outlined(grid[2])
        }
        assertBoxes(grid - grid[2], outlined.detect())
    }

    @Test
    fun keepsSparsePanels() {
        val page = Page().apply {
            grid.forEach(::art)
            // A short caption in an otherwise empty panel.
            outlined(grid[2])
            for (i in 0 until 8) fill(Box(200 + i * 14, 440, 208 + i * 14, 454)) { x, _ ->
                if (x % 14 < 9) 20 else 250
            }
            // A dark scene with little contrast.
            fill(grid[0]) { _, _ -> 8 }
            fill(Box(100, 100, 200, 250)) { _, _ -> 32 }
        }
        assertBoxes(grid, page.detect())
    }

    @Test
    fun keepsOpenLineDrawings() {
        val page = Page().apply {
            grid.drop(1).forEach(::art)
            // No frame: the gutter runs into the drawing and leaves only solid ink.
            fill(grid[0]) { x, y -> if ((x + y) % 40 < 10 || y in 160..166) 10 else 250 }
        }
        assertEquals(5, page.detect().size)
    }

    /** A framed panel drawn over others, with a white [halo] around the frame if wanted. */
    private fun Page.inset(b: Box, halo: Int = 0) = apply {
        fill(Box(b.left - halo, b.top - halo, b.right + halo, b.bottom + halo)) { _, _ -> 250 }
        fill(b) { _, _ -> 10 }
        fill(Box(b.left + 3, b.top + 3, b.right - 3, b.bottom - 3)) { x, y ->
            70 + (x * 7 + y * 3) % 90
        }
    }

    private fun Page.scenes(panels: List<Box>) = apply {
        panels.forEach { p ->
            fill(p) { _, _ -> 10 }
            fill(Box(p.left + 3, p.top + 3, p.right - 3, p.bottom - 3)) { x, y ->
                90 + (x / 9 * 31 + y / 7 * 17) % 110
            }
        }
    }

    @Test
    fun showsInsetTogetherWithThePanelsItOverlaps() {
        // Across the gutter between the two upper panels: small, large, and with a white rim.
        for ([inset, halo] in listOf(
            Box(250, 140, 350, 180) to 0, Box(230, 90, 370, 240) to 0, Box(230, 90, 370, 240) to 8,
            Box(160, 90, 330, 240) to 8,
        )) {
            val page = Page().scenes(grid).inset(inset, halo)
            assertBoxes(listOf(Box(30, 30, 570, 300)) + grid.drop(2), page.detect())
        }
    }

    @Test
    fun showsInsetInOrderIfTogetherWouldSwallowAnotherPanel() {
        for (halo in listOf(0, 8)) {
            val page = Page().scenes(grid).inset(Box(320, 530, 480, 650), halo)
            val both = Box(220, 600, 570, 870).union(grid[2])
            // The union would also swallow the small panel beside it, so the inset stays separate.
            assertTrue(both.intersectionArea(grid[3]) > 0)
            assertBoxes(
                grid.take(3) + Box(320, 530, 480, 650) + grid.drop(3), page.detect(),
            )
        }
    }

    @Test
    fun showsInsetInOrderIfTogetherWouldBeTheWholePage() {
        val four = listOf(
            Box(30, 30, 290, 440), Box(310, 30, 570, 440),
            Box(30, 460, 290, 870), Box(310, 460, 570, 870),
        )
        val inset = Box(200, 330, 400, 570)
        for (halo in listOf(0, 8)) {
            val page = Page().scenes(four).inset(inset, halo)
            assertBoxes(four.take(2) + inset + four.drop(2), page.detect())
        }
        // Two insets: each has its own place, the left one before the right one.
        val rows = listOf(Box(30, 30, 570, 440), Box(30, 460, 570, 870))
        val insets = listOf(Box(80, 350, 240, 550), Box(360, 350, 520, 550))
        val page = Page().scenes(rows)
        insets.forEach { page.inset(it, halo = 8) }
        assertBoxes(rows.take(1) + insets + rows.drop(1), page.detect())
    }

    @Test
    fun rimOfAnInsetDoesNotSplitDarkPanels() {
        // What is left of the upper right panel beside the rim is dark, just like a frame.
        val panels = listOf(Box(30, 30, 190, 440), Box(210, 30, 570, 440), Box(30, 460, 570, 870))
        val inset = Box(120, 300, 300, 600)
        val page = Page().apply {
            panels.forEach { p -> fill(p) { x, y -> 10 + (x / 9 * 31 + y / 7 * 17) % 40 } }
            inset(inset, 12)
        }
        assertBoxes(panels.take(2) + inset + panels.drop(2), page.detect())
    }

    @Test
    fun findsGuttersBesideArtAsBrightAsThem() {
        // Pale skies behind thin grey frames that the gutter's colour leaks through.
        val strips = listOf(Box(0, 0, 600, 220), Box(0, 226, 600, 440), Box(0, 446, 600, 900))
        val page = Page().apply {
            for (s in strips) {
                fill(s) { _, _ -> 236 }
                fill(Box(0, s.top, 600, s.top + 2)) { x, _ -> if (x % 50 == 0) 235 else 150 }
                fill(Box(0, s.bottom - 60, 600, s.bottom)) { x, y -> 40 + (x * 7 + y * 3) % 90 }
            }
        }
        assertBoxes(strips, page.detect())
    }

    @Test
    fun keepsSpeechBubbleReachingIntoTheGutter() {
        val top = Box(30, 30, 570, 400)
        val bottom = Box(30, 440, 570, 870)
        val page = Page().apply {
            art(top)
            art(bottom)
            // A tail joins the panels, and the bubble it belongs to rises above the lower one.
            fill(Box(300, 400, 304, 440)) { _, _ -> 20 }
            fill(Box(280, 425, 330, 440)) { _, _ -> 20 }
        }
        assertEquals(2, page.detect().size)
        val bubbled = Page().apply {
            art(top)
            art(bottom)
            fill(Box(280, 425, 330, 440)) { _, _ -> 20 }
            fill(
                Box(
                    560,
                    380,
                    600,
                    460
                )
            ) { x, y -> if (x == 598 || y == 380 || y == 459) 20 else 250 }
        }
        assertEquals(true, bubbled.detect().any { it.top <= 425 && it.bottom >= 870 })
    }

    @Test
    fun showsSpeechBubbleAcrossAGutterInFull() {
        // The bubble belongs to the lower or the right panel, where most of it is.
        for ([first, second, bubble] in listOf(
            Triple(Box(30, 30, 570, 430), Box(30, 450, 570, 870), Box(200, 405, 260, 500)),
            Triple(Box(30, 30, 290, 870), Box(310, 30, 570, 870), Box(265, 300, 400, 350)),
        )) {
            val page = Page().apply {
                art(first)
                art(second)
                fill(bubble) { _, _ -> 10 }
                fill(
                    Box(
                        bubble.left + 2,
                        bubble.top + 2,
                        bubble.right - 2,
                        bubble.bottom - 2
                    )
                ) { x, y ->
                    if (x % 9 < 3 && y % 12 in 4..8 && x < bubble.right - 8) 10 else 255
                }
                // The outline is fine and has faded away in one place within the gutter.
                val hole =
                    if (first.right == second.right) Box(bubble.right - 2, 440, bubble.right, 442)
                    else Box(300, bubble.top, 302, bubble.top + 2)
                fill(hole) { _, _ -> 255 }
            }
            val upright = first.right == second.right
            val grown =
                if (upright) second.copy(top = bubble.top) else second.copy(left = bubble.left)
            assertBoxes(listOf(first, grown), page.detect())
        }
    }

    /** A flat grey box with a dark outline and lettering. */
    private fun Page.caption(b: Box) = apply {
        fill(b) { _, _ -> 10 }
        fill(Box(b.left + 2, b.top + 2, b.right - 2, b.bottom - 2)) { x, y ->
            val isInside = x in b.left + 10 until b.right - 10 && y in b.top + 8 until b.bottom - 8
            if (isInside && x % 9 < 4 && y % 12 in 4..9) 10 else 170
        }
    }

    @Test
    fun showsCaptionAcrossAGutterInFull() {
        // From small to so wide that it hides much of the gutter.
        for (width in listOf(60, 160, 280)) {
            val first = Box(30, 30, 570, 430)
            val second = Box(30, 450, 570, 870)
            val page = Page().apply {
                art(first)
                art(second)
                caption(Box(100, 380, 100 + width, 470))
            }
            assertBoxes(listOf(first.copy(bottom = 470), second), page.detect())
        }
        val left = Box(30, 30, 290, 870)
        val right = Box(310, 30, 570, 870)
        val page = Page().apply {
            art(left)
            art(right)
            caption(Box(270, 300, 420, 400))
        }
        assertBoxes(listOf(left, right.copy(left = 270)), page.detect())
    }

    @Test
    fun captionBesideFlatArtDoesNotSplitThePanel() {
        // Night above pale clouds, each of which can pass for a gutter.
        val first = Box(30, 30, 570, 300)
        val second = Box(30, 320, 570, 870)
        val page = Page().apply {
            art(first)
            fill(second) { _, _ -> 29 }
            fill(Box(34, 324, 566, 780)) { x, y -> if ((x / 40 + y / 40) % 2 == 0) 49 else 62 }
            fill(Box(34, 780, 566, 866)) { _, _ -> 232 }
            caption(Box(340, 770, 540, 850))
        }
        assertBoxes(listOf(first, second), page.detect())
    }

    @Test
    fun smallPanelsWithLetteringAreNoCaptions() {
        val title = Box(30, 30, 250, 130)
        val panels =
            listOf(title, Box(270, 30, 570, 400), Box(30, 150, 250, 400), Box(30, 420, 570, 870))
        val page = Page().apply {
            panels.drop(1).forEach(::art)
            caption(title)
        }
        assertEquals(4, page.detect().size)
    }

    @Test
    fun insetInsideOnePanelStaysPartOfIt() {
        for (halo in listOf(0, 8)) {
            val page = Page().scenes(grid).inset(Box(60, 350, 200, 450), halo)
            assertBoxes(grid, page.detect())
        }
    }

    @Test
    fun slantedPanelsStaySeparate() {
        val page = Page()
        // Three panels with slanted gutters; their boxes overlap without any being an inset.
        page.fill(Box(30, 30, 570, 430)) { x, y ->
            val shifted = x - 30 + (y - 30) / 8
            if (shifted % 200 < 15 && shifted > 100) 250 else 90 + (x / 9 * 31 + y / 7 * 17) % 110
        }
        page.scenes(listOf(Box(30, 460, 570, 870)))
        assertEquals(4, page.detect().size)
    }

    @Test
    fun fallsBackToWholePage() {
        val whole = listOf(Box(0, 0, 600, 900))
        assertEquals(whole, Page().detect())
        assertEquals(whole, Page().apply { art(Box(0, 0, 600, 900)) }.detect())
    }
}
