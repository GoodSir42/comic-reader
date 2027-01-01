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
 * The page is first cut along straight gutters that run all the way across it, which are
 * unmistakable. What remains is searched for panels with other layouts:
 *
 * The gutter is flood-filled inwards from the page border and stops at edges, i.e. where the
 * brightness departs from the gutter colour. Whatever the fill cannot reach is panel content.
 * Panels joined by artwork or speech bubbles that cross a gutter are then split along bands that
 * are almost entirely gutter. Panels of one solid colour are left out, as they are usually padding.
 *
 * An inset, i.e. a panel drawn on top of the boundary between others, most likely belongs to them. It
 * is shown in one view with the panels it overlaps, or by itself if that view would be too large.
 * Captions and speech bubbles across a boundary are shown in full with the panel holding most of them.
 */
object PanelDetector {
    private const val TOLERANCE = 28
    private const val MIN_PANEL_AREA = 0.015
    private const val MIN_PANEL_SIDE = 0.06
    private const val MIN_SOLIDITY = 0.5

    /** For parts of a page, which are likely to be a single panel already. */
    private const val MIN_PART_SOLIDITY = 0.9

    /** Share of a straight gutter's pixels that must have its colour, and how closely. */
    private const val STRAIGHT_PURITY = 0.99
    private const val STRAIGHT_TOLERANCE = 14

    /** Stricter than [TOLERANCE], so that dark scenes with little contrast still count as art. */
    private const val BLANK_TOLERANCE = 16
    private const val BLANK_MAX_MARKS = 0.001

    /** Beyond this share of the page, showing an inset with its neighbours is no longer a zoom. */
    private const val MAX_GROUP_AREA = 0.7

    /** How far anti-aliasing may take a frame's brightness from its actual one. */
    private const val FRAME_TOLERANCE = 45
    private const val MIN_FRAME_CONTRAST = 80

    /** Width of a speech bubble's outline, including the soft edge inside it. */
    private const val OUTLINE = 4

    /** Returns panels in left-to-right, top-to-bottom reading order; the whole page if unsure. */
    fun detect(gray: IntArray, width: Int, height: Int): List<Box> {
        require(gray.size == width * height)
        val page = Box(0, 0, width, height)
        if (width < 32 || height < 32) return listOf(page)

        val captions = CaptionFinder(gray, width, height).find()
        val bubbles = Bubbles(gray, width, height, width / 2, height / 4, captions)
        val cells = straightCells(gray, width, height, bubbles)
        if (cells.size > 1) {
            val panels =
                readingOrder(cells).flatMap { searchCell(it, gray, width, height, captions) }
            return bubbles.keepWhole(panels).ifEmpty { listOf(page) }
        }

        val tried = mutableListOf<Int>()
        val results = mutableListOf<Result>()
        for (colour in listOf(255, 0, borderColour(gray, width, height))) {
            if (tried.any { abs(it - colour) < TOLERANCE / 2 }) continue
            tried += colour
            detectWithGutter(gray, width, height, colour, captions)?.let(results::add)
        }
        // With art running off the page, a flat colour in it can pass for the gutter. The shapes
        // left over are then ragged, whereas real panels fill their boxes.
        val best = results.filter { it.found > 1 && it.solidity >= MIN_SOLIDITY }
            .maxByOrNull { it.solidity }
            ?: results.firstOrNull { it.found == 1 }
        return best?.panels ?: listOf(page)
    }

    /** Cuts the page along straight white or black gutters, whichever yields more. */
    private fun straightCells(gray: IntArray, w: Int, h: Int, bubbles: Bubbles): List<Box> {
        val minSide = (min(w, h) * MIN_PANEL_SIDE).toInt()
        val cutters = listOf(255, 0).map { StraightCutter(gray, w, it, minSide, bubbles.captions) }
        val [cells, cutter] = cutters.map { it.cut(Box(0, 0, w, h)) to it }.maxBy { it.first.size }
        cutter.cuts.forEach(bubbles::addAcross)
        return cells
    }

    /**
     * Lettering that cuts run through: [captions], and speech bubbles, i.e. closed white areas of at
     * most [maxWidth] by [maxHeight] that continue on both sides of the cut.
     */
    private class Bubbles(
        private val gray: IntArray, private val w: Int, private val h: Int,
        private val maxWidth: Int, private val maxHeight: Int,
        val captions: List<Box>,
    ) {
        private val found = mutableListOf<Box>()
        private val seen = BooleanArray(gray.size)

        /** [cut] is the whole band between two panels. */
        fun addAcross(cut: Cut) {
            val band = cut.band
            val middle = if (cut.isRow) band.copy(top = (band.top + band.bottom) / 2)
            else band.copy(left = (band.left + band.right) / 2)
            val line = if (cut.isRow) (middle.left until middle.right).map { middle.top * w + it }
            else (middle.top until middle.bottom).map { it * w + middle.left }

            fun isAcross(area: Box) =
                if (cut.isRow) area.top < band.top && area.bottom > band.bottom
                else area.left < band.left && area.right > band.right
            found += captions.filter { it.intersectionArea(band) > 0 && isAcross(it) }
            for (start in line) whiteArea(start)?.takeIf(::isAcross)?.let(found::add)
        }

        /** Extends the panel that holds most of a caption or bubble to all of it. */
        fun keepWhole(panels: List<Box>): List<Box> {
            val kept = panels.toMutableList()
            for (bubble in found) {
                val i = panels.indices.maxByOrNull { panels[it].intersectionArea(bubble) } ?: break
                if (panels[i].intersectionArea(bubble) == 0L) continue
                // Includes the outline.
                val outlined = Box(
                    max(0, bubble.left - OUTLINE), max(0, bubble.top - OUTLINE),
                    min(w, bubble.right + OUTLINE), min(h, bubble.bottom + OUTLINE),
                )
                kept[i] = kept[i].union(outlined)
            }
            return kept
        }

        /**
         * Whether all pixels around [i] are white as well. Fine outlines fade in places, and this
         * keeps the bubble from leaking out through such holes.
         */
        private fun isWhite(i: Int): Boolean {
            val x = i % w
            val y = i / w
            for (ny in max(0, y - 1)..min(h - 1, y + 1)) for (nx in max(0, x - 1)..min(
                w - 1,
                x + 1
            )) {
                if (gray[ny * w + nx] < 255 - TOLERANCE) return false
            }
            return true
        }

        /** Bounds of the white area around [start], or null if it is too large for a bubble. */
        private fun whiteArea(start: Int): Box? {
            if (seen[start] || !isWhite(start)) return null
            val stack = ArrayDeque(listOf(start))
            seen[start] = true
            var left = w
            var top = h
            var right = 0
            var bottom = 0
            fun visit(i: Int) {
                if (!seen[i] && isWhite(i)) {
                    seen[i] = true
                    stack.addLast(i)
                }
            }
            // Goes through all of it, even if too large, so that no other start repeats the search.
            while (stack.isNotEmpty()) {
                val i = stack.removeLast()
                val x = i % w
                val y = i / w
                left = min(left, x)
                right = max(right, x + 1)
                top = min(top, y)
                bottom = max(bottom, y + 1)
                if (x > 0) visit(i - 1)
                if (x < w - 1) visit(i + 1)
                if (y > 0) visit(i - w)
                if (y < h - 1) visit(i + w)
            }
            val area = Box(left, top, right, bottom)
            return area.takeIf { it.width <= maxWidth && it.height <= maxHeight }
        }
    }

    /** The [band] between two panels; [isRow] if it lies between an upper and a lower one. */
    private class Cut(val band: Box, val isRow: Boolean)

    /**
     * Looks for further panels within [cell]. Returns only the cell itself if there are no clear
     * ones, and nothing if it is blank.
     */
    private fun searchCell(
        cell: Box, gray: IntArray, w: Int, h: Int, captions: List<Box>,
    ): List<Box> {
        val part = IntArray(cell.width * cell.height) {
            gray[(cell.top + it / cell.width) * w + cell.left + it % cell.width]
        }
        val whole = Box(0, 0, cell.width, cell.height)
        if (isBlank(whole, part, BooleanArray(part.size), cell.width, max(3, min(w, h) / 60))) {
            return emptyList()
        }
        val within = captions.filter { it.intersectionArea(cell) == it.area }.map {
            Box(
                it.left - cell.left, it.top - cell.top, it.right - cell.left, it.bottom - cell.top,
            )
        }
        val found = listOf(255, 0)
            .mapNotNull { detectWithGutter(part, cell.width, cell.height, it, within, w, h) }
            .filter { it.found > 1 && it.solidity >= MIN_PART_SOLIDITY }
            .maxByOrNull { it.solidity }
            ?: return listOf(pad(cell, w, h, w, h))
        return found.panels.map {
            Box(
                it.left + cell.left, it.top + cell.top, it.right + cell.left, it.bottom + cell.top,
            )
        }
    }

    private fun pad(box: Box, w: Int, h: Int, pageWidth: Int, pageHeight: Int): Box {
        val pad = max(1, min(pageWidth, pageHeight) / 150)
        return Box(
            max(0, box.left - pad), max(0, box.top - pad),
            min(w, box.right + pad), min(h, box.bottom + pad),
        )
    }

    /**
     * Cuts boxes along bands of evenly [colour]ed lines that run all the way across and have
     * something else right beside them: along half of both sides, or along all of one side if the
     * band is narrow, as the other may hold an open drawing or panels further away. Unlike the flood fill, this is not misled by
     * artwork that is nearly as bright as the gutter, e.g. a pale sky behind a thin frame.
     */
    private class StraightCutter(
        private val gray: IntArray, private val w: Int, private val colour: Int,
        private val minSide: Int, private val captions: List<Box>,
    ) {
        val cuts = mutableListOf<Cut>()

        fun cut(box: Box): List<Box> {
            val trimmed = trim(box) ?: return emptyList()
            for (isRow in listOf(true, false)) {
                val parts = parts(trimmed, isRow)
                if (parts.size > 1) return parts.flatMap(::cut)
            }
            return listOf(trimmed)
        }

        /** Ignores what lies under captions, unless they leave too little to tell. */
        private fun share(box: Box, isRow: Boolean, line: Int, tolerance: Int): Double {
            val length = if (isRow) box.width else box.height
            val hiding = captions.filter {
                if (isRow) line in it.top until it.bottom else line in it.left until it.right
            }
            var count = 0
            var visible = 0
            for (at in 0 until length) {
                val x = if (isRow) box.left + at else line
                val y = if (isRow) line else box.top + at
                if (hiding.any { x in it.left until it.right && y in it.top until it.bottom }) continue
                visible++
                if (abs(gray[y * w + x] - colour) <= tolerance) count++
            }
            return if (visible * 10 < length * 3) 0.0 else count.toDouble() / visible
        }

        private fun isGutter(box: Box, isRow: Boolean, line: Int) =
            share(box, isRow, line, STRAIGHT_TOLERANCE) >= STRAIGHT_PURITY

        /** Removes the margins. */
        private fun trim(box: Box): Box? {
            val top = (box.top until box.bottom).firstOrNull { !isGutter(box, true, it) }
                ?: return null
            val bottom = (box.top until box.bottom).last { !isGutter(box, true, it) } + 1
            val rows = box.copy(top = top, bottom = bottom)
            val left = (box.left until box.right).firstOrNull { !isGutter(rows, false, it) }
                ?: return null
            val right = (box.left until box.right).last { !isGutter(rows, false, it) } + 1
            return rows.copy(left = left, right = right)
        }

        private fun parts(box: Box, isRow: Boolean): List<Box> {
            val start = if (isRow) box.top else box.left
            val end = if (isRow) box.bottom else box.right

            // Share of the gutter's colour right beside it, in the line that has the least.
            fun beside(lines: IntRange) = lines.filter { it in start until end }
                .minOfOrNull { share(box, isRow, it, TOLERANCE) } ?: 1.0

            fun hasEdge(before: Double, after: Double, width: Int) =
                max(before, after) <= 0.5 || min(before, after) <= 0.1 && width < minSide

            val parts = mutableListOf<Box>()
            var from = start
            fun close(to: Int) {
                parts += if (isRow) box.copy(top = from, bottom = to)
                else box.copy(left = from, right = to)
            }

            var line = start
            while (line < end) {
                if (!isGutter(box, isRow, line)) {
                    line++
                    continue
                }
                val first = line
                while (line < end && isGutter(box, isRow, line)) line++
                if (line - first >= 2 && first - from >= minSide && end - line >= minSide &&
                    hasEdge(
                        beside(first - 4 until first),
                        beside(line until line + 4),
                        line - first
                    )
                ) {
                    close(first)
                    cuts += Cut(
                        if (isRow) box.copy(top = first, bottom = line)
                        else box.copy(left = first, right = line),
                        isRow,
                    )
                    from = line
                }
            }
            close(end)
            return parts
        }
    }

    /**
     * [solidity] is the share of the panels' area that is content rather than gutter. Blank panels
     * lower it: if there is a lot of blank area, the actual gutter was probably taken for panels.
     * [found] counts the panels before insets were joined with others. [panels] are in reading order.
     */
    private class Result(val panels: List<Box>, val found: Int, val solidity: Double)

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

    /** Sizes are judged by those of the page, of which [gray] may be a part. */
    private fun detectWithGutter(
        gray: IntArray, w: Int, h: Int, colour: Int, captions: List<Box>,
        pageWidth: Int = w, pageHeight: Int = h,
    ): Result? {
        val gutter = floodGutter(gray, w, h, colour)
        val pageArea = pageWidth.toLong() * pageHeight
        val noise = max(4L, pageArea / 40_000)
        val components = components(gutter, w, h).filter { it.area >= noise }
        if (components.isEmpty()) return null

        val minArea = (pageArea * MIN_PANEL_AREA).toLong()
        val minSide = (min(pageWidth, pageHeight) * MIN_PANEL_SIDE).toInt()
        fun isPanel(b: Box) = b.area >= minArea && min(b.width, b.height) >= minSide

        val [large, small] = components.partition(::isPanel)
        val [floating, grounded] = large.partition { isInset(it, large) }
        val splitter = Splitter(
            gray, gutter, w, h, colour, minSide, max(2, min(pageWidth, pageHeight) / 250),
        )
        // A cut may leave corners with hardly anything in them, e.g. a bit of a line.
        val [pieces, scraps] = grounded.flatMap(splitter::split)
            .partition { piece -> contentBounds(piece, gutter, w)?.let(::isPanel) == true }
        val panels = mergeOverlapping(pieces).toMutableList()
        val insets = floating + splitter.insets

        // Free-standing lettering arrives as many tiny components: group it, then keep it with
        // the panel it sits next to so that no text is lost.
        val loose = small + scraps.mapNotNull { contentBounds(it, gutter, w) }
        for (group in cluster(loose, max(pageWidth, pageHeight) / 60)) {
            if (insets.any { it.intersectionArea(group) > group.area / 2 }) continue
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
            if (panel.gapTo(group) <= max(
                    pageWidth,
                    pageHeight
                ) / 40 && grown.area <= panel.area * 5 / 4 &&
                !overlapsOthers
            ) {
                panels[nearest] = grown
            }
        }
        val found = mergeOverlapping(panels)
        if (found.isEmpty() || !explainsPage(found, gutter, w, h)) return null
        val inset = max(3, min(pageWidth, pageHeight) / 60)
        val result = found.filterNot { isBlank(it, gray, gutter, w, inset) }
        // A single panel is only an answer if it dominates the page (it then trims the margins).
        if (result.isEmpty() || result.size == 1 && result[0].area < pageArea * 2 / 5) return null

        val content = result.sumOf { p ->
            (p.top until p.bottom).sumOf { y -> (p.left until p.right).count { !gutter[y * w + it] } }
        }
        val bubbles = Bubbles(gray, w, h, pageWidth / 2, pageHeight / 4, captions)
        splitter.cuts.forEach(bubbles::addAcross)
        val padded =
            placeInsets(bubbles.keepWhole(result), insets, (pageArea * MAX_GROUP_AREA).toLong())
                .map { pad(it, w, h, pageWidth, pageHeight) }
        return Result(padded, result.size, content.toDouble() / found.sumOf { it.area })
    }

    private fun contentBounds(box: Box, gutter: BooleanArray, w: Int): Box? {
        var bounds: Box? = null
        for (y in box.top until box.bottom) {
            val xs = box.left until box.right
            val first = xs.firstOrNull { !gutter[y * w + it] } ?: continue
            val row = Box(first, y, xs.last { !gutter[y * w + it] } + 1, y + 1)
            bounds = bounds?.union(row) ?: row
        }
        return bounds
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

    /**
     * Whether [box] stands free, e.g. thanks to a white rim, but lies on top of the boundary between
     * [others]. Slanted neighbours overlap as well, but only with a small part of their boxes.
     */
    private fun isInset(box: Box, others: List<Box>): Boolean {
        val overlaps = others.filter { it != box && it.area > box.area }
            .map { it.intersectionArea(box) }
            .filter { it >= box.area / 10 }
        return overlaps.size > 1 && overlaps.sum() >= box.area * 6 / 10
    }

    /**
     * Returns the panels in reading order. Each inset is joined to its neighbours, or takes its own
     * place by where it starts: after panels that start higher up, or as high but further left.
     */
    private fun placeInsets(panels: List<Box>, insets: List<Box>, maxArea: Long): List<Box> {
        var views = panels
        val separate = mutableListOf<Box>()
        for (inset in insets) {
            val neighbours = views.filter { it.intersectionArea(inset) >= inset.area / 20 }
            // Inside a single panel, or in a view that is already joined, it needs no extra step.
            if (neighbours.size < 2) continue
            val joined = neighbours.fold(inset, Box::union)
            val others = views - neighbours.toSet()
            if (joined.area <= maxArea &&
                others.none { it.intersectionArea(joined) > it.area / 10 }
            ) {
                views = others + joined
            } else {
                separate += inset
            }
        }
        val ordered = readingOrder(views).toMutableList()
        for (inset in separate.sortedWith(compareBy(Box::top, Box::left))) {
            val slack = inset.height / 8
            val next = ordered.indexOfFirst {
                it.top > inset.top + slack || it.top >= inset.top - slack && it.left > inset.left
            }
            ordered.add(if (next < 0) ordered.size else next, inset)
        }
        return ordered
    }

    /** Cuts boxes along bands that are almost entirely gutter, and collects [insets] crossing them. */
    private class Splitter(
        private val gray: IntArray,
        private val gutter: BooleanArray,
        private val w: Int,
        private val h: Int,
        private val colour: Int,
        private val minSide: Int,
        private val minBand: Int,
    ) {
        val insets = mutableListOf<Box>()
        val cuts = mutableListOf<Cut>()

        /** Recursively cuts [box] along the widest band. */
        fun split(box: Box): List<Box> {
            val rows = Lines(box.height, box.width)
            val cols = Lines(box.width, box.height)
            for (y in 0 until box.height) for (x in 0 until box.width) {
                val px = box.left + x
                val py = box.top + y
                if (insets.any { px in it.left until it.right && py in it.top until it.bottom }) {
                    rows.covered[y]++
                    cols.covered[x]++
                } else if (!gutter[py * w + px]) {
                    rows.add(y, x)
                    cols.add(x, y)
                }
            }
            val rowBand = widestBand(rows.content, rows::limit, minSide, minBand)
            val colBand = widestBand(cols.content, cols::limit, minSide, minBand)
            // An inset across the cut, or one that so far hides a gutter, changes what is found.
            val inset = rowBand?.let { insetAcross(rows, it, box, true) }
                ?: colBand?.let { insetAcross(cols, it, box, false) }
                ?: if (rowBand == null && colBand == null) {
                    bridgedBands(rows).firstNotNullOfOrNull { insetAcross(rows, it, box, true) }
                        ?: bridgedBands(cols).firstNotNullOfOrNull {
                            insetAcross(cols, it, box, false)
                        }
                } else {
                    null
                }
            if (inset != null) {
                insets += inset
                return split(box)
            }
            val parts = when {
                rowBand != null && (colBand == null || rowBand.count() >= colBand.count()) -> {
                    val cut = emptiest(rows.content, rowBand)
                    cuts += Cut(
                        box.copy(top = box.top + cut.first, bottom = box.top + cut.last + 1), true,
                    )
                    listOf(
                        box.copy(bottom = box.top + cut.first),
                        box.copy(top = box.top + cut.last + 1),
                    )
                }

                colBand != null -> {
                    val cut = emptiest(cols.content, colBand)
                    cuts += Cut(
                        box.copy(left = box.left + cut.first, right = box.left + cut.last + 1),
                        false,
                    )
                    listOf(
                        box.copy(right = box.left + cut.first),
                        box.copy(left = box.left + cut.last + 1),
                    )
                }

                else -> return listOf(box)
            }
            return parts.flatMap(::split)
        }

        /**
         * The longest stretch of [band] without any content, so that e.g. the top of a speech
         * bubble that reaches into it is kept; all of it if something crosses it completely.
         */
        private fun emptiest(content: IntArray, band: IntRange): IntRange {
            var best = IntRange.EMPTY
            var start = band.first
            for (i in band.first..band.last + 1) {
                if (i <= band.last && content[i] == 0) continue
                if (i - start > best.count()) best = start until i
                start = i + 1
            }
            return if (best.isEmpty()) band else best
        }

        /** Content of each row or column of a box. What lies under a known inset is [covered]. */
        private class Lines(count: Int, val extent: Int) {
            val content = IntArray(count)
            val covered = IntArray(count)
            val first = IntArray(count)
            val last = IntArray(count)

            fun add(line: Int, at: Int) {
                if (content[line]++ == 0) first[line] = at
                last[line] = at
            }

            /** Most content that a line of the gutter may have; negative if too little is visible. */
            fun limit(line: Int) =
                if (covered[line] * 10 > extent * 7) -1 else (extent - covered[line]) * 12 / 100

            /** Whether a single solid piece interrupts the line, with gutter on both sides of it. */
            fun isBridged(line: Int, minSpan: Int): Boolean {
                val span = last[line] - first[line] + 1
                return first[line] > 0 && last[line] < extent - 1 && span >= minSpan &&
                        content[line] * 10 >= span * 9
            }
        }

        /** Runs of lines that would be a gutter if it were not for one solid piece across them. */
        private fun bridgedBands(lines: Lines): List<IntRange> {
            val bands = mutableListOf<IntRange>()
            var start = -1
            for (i in minSide..lines.content.size - minSide) {
                val continues = i < lines.content.size - minSide && lines.isBridged(i, minSide)
                val same = continues && start >= 0 &&
                        abs(lines.first[i] - lines.first[start]) <= 3 &&
                        abs(lines.last[i] - lines.last[start]) <= 3
                if (start >= 0 && !same) {
                    if (i - start >= minBand) bands += start until i
                    start = -1
                }
                if (continues && start < 0) start = i
            }
            return bands
        }

        /**
         * The framed panel that crosses [band] of [box], if any. Speech bubbles and artwork can cross
         * a gutter too, but have no straight frame that closes on both sides of it.
         */
        private fun insetAcross(lines: Lines, band: IntRange, box: Box, isRow: Boolean): Box? {
            val middle = (band.first + band.last) / 2
            if (!lines.isBridged(middle, minSide)) return null
            // Seen along the gutter: "at" runs along it, "line" across it.
            val atStart = if (isRow) box.left else box.top
            val lineStart = if (isRow) box.top else box.left
            val from = atStart + lines.first[middle]
            val to = atStart + lines.last[middle]
            val lineCount = if (isRow) h else w
            fun pixel(line: Int, at: Int) = if (isRow) gray[line * w + at] else gray[at * w + line]

            val centre = lineStart + middle
            val frame = (0..4).map { pixel(centre, from + it) }.maxBy { abs(it - colour) }
            if (abs(frame - colour) < MIN_FRAME_CONTRAST) return null
            fun isFrame(line: Int, at: Int) = abs(pixel(line, at) - frame) <= FRAME_TOLERANCE
            fun hasSides(line: Int) =
                (0..4).any { isFrame(line, from + it) } && (0..4).any { isFrame(line, to - it) }

            /** Follows the sides and returns the last line where the frame closes, or -1. */
            fun end(step: Int): Int {
                var closed = -1
                var gaps = 0
                var line = centre
                while (line in 0 until lineCount && gaps <= 2) {
                    if (hasSides(line)) gaps = 0 else gaps++
                    val outside = lineStart + if (step < 0) band.first else band.last
                    val isBeyondGutter = (line - outside) * step > 0
                    if (isBeyondGutter && (from..to).count { isFrame(line, it) } * 100 >=
                        (to - from + 1) * 85
                    ) {
                        closed = line
                    }
                    line += step
                }
                return closed
            }

            val near = end(-1)
            val far = end(1)
            if (near < 0 || far < 0 || far - near + 1 < minSide) return null
            return if (isRow) Box(from, near, to + 1, far + 1) else Box(near, from, far + 1, to + 1)
        }
    }

    private fun widestBand(
        content: IntArray, limit: (Int) -> Int, minSide: Int, minBand: Int,
    ): IntRange? {
        var best: IntRange? = null
        var start = -1
        for (i in minSide..content.size - minSide) {
            if (i < content.size - minSide && content[i] <= limit(i)) {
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
