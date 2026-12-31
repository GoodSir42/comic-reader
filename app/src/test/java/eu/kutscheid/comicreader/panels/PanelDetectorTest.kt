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
        assertBoxes(grid, Page().apply { grid.forEach(::outlined) }.detect())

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

    @Test
    fun fallsBackToWholePage() {
        val whole = listOf(Box(0, 0, 600, 900))
        assertEquals(whole, Page().detect())
        assertEquals(whole, Page().apply { art(Box(0, 0, 600, 900)) }.detect())
    }
}
