package eu.kutscheid.comicreader.panels

import eu.kutscheid.comicreader.panels.PanelDetector.TOLERANCE
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Axis-aligned box; [right] and [bottom] are exclusive. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val area get() = width.toLong() * height

    fun union(o: Box) =
        Box(min(left, o.left), min(top, o.top), max(right, o.right), max(bottom, o.bottom))

    fun intersectionArea(o: Box): Long {
        val w = min(right, o.right) - max(left, o.left)
        val h = min(bottom, o.bottom) - max(top, o.top)
        return if (w <= 0 || h <= 0) 0 else w.toLong() * h
    }

    /** Largest per-axis gap between the boxes, 0 if they touch or overlap. */
    fun gapTo(o: Box): Int = max(
        0,
        max(
            max(left, o.left) - min(right, o.right),
            max(top, o.top) - min(bottom, o.bottom),
        ),
    )
}

/**
 * Finds comic panels in a grayscale page.
 *
 * The gutter is flood-filled inwards from the page border and stops at edges, i.e. where the
 * brightness departs from the gutter colour. Whatever the fill cannot reach is panel content.
 * Panels joined by artwork or speech bubbles that cross a gutter are then split along bands that
 * are almost entirely gutter. Panels of one solid colour are left out, as they are usually padding.
 */
object PanelDetector {
    private const val TOLERANCE = 28
    private const val MIN_PANEL_AREA = 0.015
    private const val MIN_PANEL_SIDE = 0.06
    private const val MIN_SOLIDITY = 0.5

    /** Stricter than [TOLERANCE], so that dark scenes with little contrast still count as art. */
    private const val BLANK_TOLERANCE = 16
    private const val BLANK_MAX_MARKS = 0.001

    /** Returns panels in left-to-right, top-to-bottom reading order; the whole page if unsure. */
    fun detect(gray: IntArray, width: Int, height: Int): List<Box> {
        require(gray.size == width * height)
        val page = Box(0, 0, width, height)
        if (width < 32 || height < 32) return listOf(page)

        val tried = mutableListOf<Int>()
        val results = mutableListOf<Result>()
        for (colour in listOf(255, 0, borderColour(gray, width, height))) {
            if (tried.any { abs(it - colour) < TOLERANCE / 2 }) continue
            tried += colour
            detectWithGutter(gray, width, height, colour)?.let(results::add)
        }
        // With art running off the page, a flat colour in it can pass for the gutter. The shapes
        // left over are then ragged, whereas real panels fill their boxes.
        val best = results.filter { it.panels.size > 1 && it.solidity >= MIN_SOLIDITY }
            .maxByOrNull { it.solidity }
            ?: results.firstOrNull { it.panels.size == 1 }
        return best?.let { readingOrder(it.panels) } ?: listOf(page)
    }

    /**
     * [solidity] is the share of the panels' area that is content rather than gutter. Blank panels
     * lower it: if there is a lot of blank area, the actual gutter was probably taken for panels.
     */
    private class Result(val panels: List<Box>, val solidity: Double)

    /** Most common brightness along the outermost pixels of the page. */
    private fun borderColour(gray: IntArray, w: Int, h: Int): Int {
        val bins = IntArray(16)
        val sums = LongArray(16)
        val inset = max(1, min(w, h) / 100)
        fun add(x: Int, y: Int) {
            val v = gray[y * w + x]
            bins[v shr 4]++
            sums[v shr 4] += v.toLong()
        }
        for (x in 0 until w) {
            add(x, inset); add(x, h - 1 - inset)
        }
        for (y in 0 until h) {
            add(inset, y); add(w - 1 - inset, y)
        }
        val best = bins.indices.maxBy { bins[it] }
        return (sums[best] / bins[best]).toInt()
    }

    private fun detectWithGutter(gray: IntArray, w: Int, h: Int, colour: Int): Result? {
        val gutter = floodGutter(gray, w, h, colour)
        val pageArea = w.toLong() * h
        val noise = max(4L, pageArea / 40_000)
        val components = components(gutter, w, h).filter { it.area >= noise }
        if (components.isEmpty()) return null

        val minArea = (pageArea * MIN_PANEL_AREA).toLong()
        val minSide = (min(w, h) * MIN_PANEL_SIDE).toInt()
        fun isPanel(b: Box) = b.area >= minArea && min(b.width, b.height) >= minSide

        val [large, small] = components.partition(::isPanel)
        val panels = mergeOverlapping(
            large.flatMap { split(it, gutter, w, minSide, max(2, min(w, h) / 250)) },
        ).toMutableList()

        // Free-standing lettering arrives as many tiny components: group it, then keep it with
        // the panel it sits next to so that no text is lost.
        for (group in cluster(small, max(w, h) / 60)) {
            if (isPanel(group) && panels.none { it.intersectionArea(group) > group.area / 2 }) {
                panels += group
                continue
            }
            val nearest = panels.indices.minByOrNull { panels[it].gapTo(group) } ?: continue
            val panel = panels[nearest]
            val grown = panel.union(group)
            val overlapsOthers = panels.indices.any {
                it != nearest &&
                        grown.intersectionArea(panels[it]) - panel.intersectionArea(panels[it]) >
                        panels[it].area / 20
            }
            if (panel.gapTo(group) <= max(w, h) / 40 && grown.area <= panel.area * 5 / 4 &&
                !overlapsOthers
            ) {
                panels[nearest] = grown
            }
        }
        val found = mergeOverlapping(panels)
        if (found.isEmpty() || !explainsPage(found, gutter, w, h)) return null
        val inset = max(3, min(w, h) / 60)
        val result = found.filterNot { isBlank(it, gray, gutter, w, inset) }
        // A single panel is only an answer if it dominates the page (it then trims the margins).
        if (result.isEmpty() || result.size == 1 && result[0].area < pageArea * 2 / 5) return null

        val content = result.sumOf { p ->
            (p.top until p.bottom).sumOf { y -> (p.left until p.right).count { !gutter[y * w + it] } }
        }
        val pad = max(1, min(w, h) / 150)
        val padded = result.map {
            Box(
                max(0, it.left - pad), max(0, it.top - pad),
                min(w, it.right + pad), min(h, it.bottom + pad),
            )
        }
        return Result(padded, content.toDouble() / found.sumOf { it.area })
    }

    /** Whether [box] is one solid colour, apart from a frame within [inset] and a few specks. */
    private fun isBlank(
        box: Box, gray: IntArray, gutter: BooleanArray, w: Int, inset: Int,
    ): Boolean {
        val inner = Box(box.left + inset, box.top + inset, box.right - inset, box.bottom - inset)
        if (inner.width <= 0 || inner.height <= 0) return false
        val histogram = IntArray(256)
        var content = 0
        for (y in inner.top until inner.bottom) for (x in inner.left until inner.right) {
            val i = y * w + x
            if (!gutter[i]) {
                histogram[gray[i]]++
                content++
            }
        }
        // Where the gutter runs into an open line drawing, only the evenly black ink is left.
        if (content < inner.area * 9 / 10) return false
        var median = 0
        var below = histogram[0]
        while (below <= content / 2) below += histogram[++median]
        val marks = histogram.indices.sumOf {
            if (abs(it - median) > BLANK_TOLERANCE) histogram[it] else 0
        }
        return marks <= content * BLANK_MAX_MARKS
    }

    private fun floodGutter(gray: IntArray, w: Int, h: Int, colour: Int): BooleanArray {
        val gutter = BooleanArray(gray.size)
        val stack = IntArray(gray.size)
        var size = 0
        fun visit(i: Int) {
            if (!gutter[i] && abs(gray[i] - colour) <= TOLERANCE) {
                gutter[i] = true
                stack[size++] = i
            }
        }
        // Start slightly inside as well: scans often have a dark line along the paper's edge.
        for (inset in 0..max(1, min(w, h) / 100)) {
            for (x in inset until w - inset) {
                visit(inset * w + x)
                visit((h - 1 - inset) * w + x)
            }
            for (y in inset until h - inset) {
                visit(y * w + inset)
                visit(y * w + w - 1 - inset)
            }
        }
        while (size > 0) {
            val i = stack[--size]
            val x = i % w
            if (x > 0) visit(i - 1)
            if (x < w - 1) visit(i + 1)
            if (i >= w) visit(i - w)
            if (i < gray.size - w) visit(i + w)
        }
        return gutter
    }

    private fun components(gutter: BooleanArray, w: Int, h: Int): List<Box> {
        val seen = gutter.copyOf()
        val stack = IntArray(gutter.size)
        val boxes = mutableListOf<Box>()
        for (start in seen.indices) {
            if (seen[start]) continue
            var size = 0
            seen[start] = true
            stack[size++] = start
            var l = w
            var t = h
            var r = 0
            var b = 0
            while (size > 0) {
                val i = stack[--size]
                val x = i % w
                val y = i / w
                l = min(l, x); r = max(r, x + 1); t = min(t, y); b = max(b, y + 1)
                for (ny in max(0, y - 1)..min(h - 1, y + 1)) {
                    for (nx in max(0, x - 1)..min(w - 1, x + 1)) {
                        val n = ny * w + nx
                        if (!seen[n]) {
                            seen[n] = true
                            stack[size++] = n
                        }
                    }
                }
            }
            boxes += Box(l, t, r, b)
        }
        return boxes
    }

    /** Recursively cuts [box] along the widest band that is almost entirely gutter. */
    private fun split(
        box: Box, gutter: BooleanArray, w: Int, minSide: Int, minBand: Int,
    ): List<Box> {
        val rows = IntArray(box.height)
        val cols = IntArray(box.width)
        for (y in 0 until box.height) for (x in 0 until box.width) {
            if (!gutter[(box.top + y) * w + box.left + x]) {
                rows[y]++
                cols[x]++
            }
        }
        val rowBand = widestBand(rows, box.width, minSide, minBand)
        val colBand = widestBand(cols, box.height, minSide, minBand)
        val parts = when {
            rowBand != null && (colBand == null || rowBand.count() >= colBand.count()) -> listOf(
                box.copy(bottom = box.top + rowBand.first),
                box.copy(top = box.top + rowBand.last + 1),
            )

            colBand != null -> listOf(
                box.copy(right = box.left + colBand.first),
                box.copy(left = box.left + colBand.last + 1),
            )

            else -> return listOf(box)
        }
        return parts.flatMap { split(it, gutter, w, minSide, minBand) }
    }

    private fun widestBand(content: IntArray, extent: Int, minSide: Int, minBand: Int): IntRange? {
        val limit = extent * 12 / 100
        var best: IntRange? = null
        var start = -1
        for (i in minSide..content.size - minSide) {
            if (i < content.size - minSide && content[i] <= limit) {
                if (start < 0) start = i
            } else if (start >= 0) {
                val length = i - start
                if (length >= minBand && length > (best?.count() ?: 0)) best = start until i
                start = -1
            }
        }
        return best
    }

    private fun mergeOverlapping(boxes: List<Box>): List<Box> =
        mergeWhile(boxes) { a, b -> a.intersectionArea(b) * 2 > min(a.area, b.area) }

    private fun cluster(boxes: List<Box>, distance: Int): List<Box> =
        // Heavily textured pages can produce thousands of specks; those are not lettering.
        if (boxes.size > 1500) emptyList() else mergeWhile(boxes) { a, b -> a.gapTo(b) <= distance }

    private fun mergeWhile(boxes: List<Box>, shouldMerge: (Box, Box) -> Boolean): List<Box> {
        val out = mutableListOf<Box>()
        for (box in boxes) {
            var current = box
            while (true) {
                val i = out.indexOfFirst { shouldMerge(it, current) }
                if (i < 0) break
                current = current.union(out.removeAt(i))
            }
            out += current
        }
        return out
    }

    /** Guards against losing art: nearly all non-gutter pixels must be inside a panel. */
    private fun explainsPage(panels: List<Box>, gutter: BooleanArray, w: Int, h: Int): Boolean {
        val covered = BooleanArray(gutter.size)
        for (p in panels) for (y in p.top until p.bottom) {
            covered.fill(true, y * w + p.left, y * w + p.right)
        }
        // The page's very edge often holds scanner shadows, so it does not count.
        val inset = min(w, h) / 50
        var content = 0
        var missed = 0
        for (y in inset until h - inset) for (x in inset until w - inset) {
            val i = y * w + x
            if (!gutter[i]) {
                content++
                if (!covered[i]) missed++
            }
        }
        return missed <= content * 0.06
    }

    /** Orders by rows, then columns, recursively, so stacked panels beside a tall one stay together. */
    internal fun readingOrder(boxes: List<Box>): List<Box> {
        if (boxes.size < 2) return boxes
        val rows = groups(boxes, { it.top }, { it.bottom })
        if (rows.size > 1) return rows.flatMap(::readingOrder)
        val cols = groups(boxes, { it.left }, { it.right })
        if (cols.size > 1) return cols.flatMap(::readingOrder)
        // Interlocking layout with no clean cut: take the top-left-most panel and retry the rest.
        val first = boxes.minBy { it.top + it.left }
        return listOf(first) + readingOrder(boxes - first)
    }

    private fun groups(boxes: List<Box>, start: (Box) -> Int, end: (Box) -> Int): List<List<Box>> {
        val out = mutableListOf<MutableList<Box>>()
        var reach = 0
        for (b in boxes.sortedBy(start)) {
            val slack = (end(b) - start(b)) / 8
            if (out.isEmpty() || start(b) < reach - slack) {
                if (out.isEmpty()) out += mutableListOf<Box>()
                out.last() += b
                reach = max(reach, end(b))
            } else {
                out += mutableListOf(b)
                reach = max(reach, end(b))
            }
        }
        return out
    }
}
