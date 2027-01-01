package eu.kutscheid.comicreader.panels

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Finds caption boxes in a grayscale page: rectangles of one flat colour with lettering in them that
 * lie on top of artwork.
 */
internal class CaptionFinder(
    private val gray: IntArray, private val w: Int, private val h: Int,
) {
    private val maxWidth = w / 2
    private val maxHeight = h / 6
    private val minWidth = w / 25
    private val minHeight = h / 70

    /** Bounds including the outline. */
    fun find(): List<Box> {
        val flat = flatPixels()
        val seen = BooleanArray(gray.size)
        val stack = IntArray(gray.size)
        val captions = mutableListOf<Box>()
        for (start in gray.indices) {
            if (!flat[start] || seen[start]) continue
            val colour = gray[start]
            var left = w
            var top = h
            var right = 0
            var bottom = 0
            var size = 0
            seen[start] = true
            stack[size++] = start
            val members = ArrayList<Int>()
            fun visit(i: Int) {
                if (flat[i] && !seen[i] && abs(gray[i] - colour) <= FLATNESS) {
                    seen[i] = true
                    stack[size++] = i
                }
            }
            while (size > 0) {
                val i = stack[--size]
                val x = i % w
                val y = i / w
                left = min(left, x)
                right = max(right, x + 1)
                top = min(top, y)
                bottom = max(bottom, y + 1)
                if (right - left <= maxWidth && bottom - top <= maxHeight) members += i
                if (x > 0) visit(i - 1)
                if (x < w - 1) visit(i + 1)
                if (y > 0) visit(i - w)
                if (y < h - 1) visit(i + w)
            }
            val area = Box(left, top, right, bottom)
            if (area.width in minWidth..maxWidth && area.height in minHeight..maxHeight &&
                isBoxWithText(area, members, colour) && isOnArt(area)
            ) {
                captions += area.grown(OUTLINE)
            }
        }
        return captions
    }

    /** Pixels that look like all those around them. */
    private fun flatPixels(): BooleanArray {
        val flat = BooleanArray(gray.size)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val value = gray[i]
            flat[i] =
                abs(gray[i - 1] - value) <= FLATNESS && abs(gray[i + 1] - value) <= FLATNESS &&
                        abs(gray[i - w] - value) <= FLATNESS && abs(gray[i + w] - value) <= FLATNESS &&
                        abs(gray[i - w - 1] - value) <= FLATNESS && abs(gray[i - w + 1] - value) <= FLATNESS &&
                        abs(gray[i + w - 1] - value) <= FLATNESS && abs(gray[i + w + 1] - value) <= FLATNESS
        }
        return flat
    }

    private fun isBoxWithText(area: Box, members: List<Int>, colour: Int): Boolean {
        // Unlike that of a speech bubble or a piece of art, its rim is straight and unbroken ...
        var onRim = 0
        for (i in members) {
            val x = i % w
            val y = i / w
            if (x < area.left + 2 || x >= area.right - 2 || y < area.top + 2 || y >= area.bottom - 2) {
                onRim++
            }
        }
        val rim = area.area - (area.width - 4L) * (area.height - 4L)
        if (onRim < rim * 85 / 100) return false
        // ... and something is written inside.
        var ink = 0
        for (y in area.top until area.bottom) for (x in area.left until area.right) {
            if (abs(gray[y * w + x] - colour) > INK_CONTRAST) ink++
        }
        return ink * 100L in area.area * 4..area.area * 50
    }

    /** Whether there is more around [area] than an empty margin, unlike around a small panel. */
    private fun isOnArt(area: Box): Boolean {
        val ring = area.grown(OUTLINE + 2)
        var count = 0
        var white = 0
        var black = 0
        fun look(x: Int, y: Int) {
            val value = gray[y * w + x]
            count++
            if (value >= 227) white++
            if (value <= 28) black++
        }
        for (x in ring.left until ring.right) {
            look(x, ring.top)
            look(x, ring.bottom - 1)
        }
        for (y in ring.top until ring.bottom) {
            look(ring.left, y)
            look(ring.right - 1, y)
        }
        return max(white, black) * 10 < count * 7
    }

    private fun Box.grown(by: Int) =
        Box(max(0, left - by), max(0, top - by), min(w, right + by), min(h, bottom + by))

    private companion object {
        const val FLATNESS = 10
        const val INK_CONTRAST = 40
        const val OUTLINE = 4
    }
}
