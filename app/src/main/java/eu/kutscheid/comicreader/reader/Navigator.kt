package eu.kutscheid.comicreader.reader

enum class ViewMode {
    PANELS,
    PAGE,

    /** One page as wide as the screen, scrolled vertically. */
    SCROLL,
    TWO_PAGES,
}

/** Classified by smallest width, so that a phone in landscape still counts as a phone. */
enum class ScreenClass(val modes: List<ViewMode>) {
    SMALL(listOf(ViewMode.PANELS, ViewMode.PAGE)),
    MEDIUM(ViewMode.entries),
    LARGE(listOf(ViewMode.PANELS, ViewMode.PAGE, ViewMode.TWO_PAGES));

    companion object {
        fun of(smallestWidthDp: Int) = when {
            smallestWidthDp < 600 -> SMALL
            smallestWidthDp < 900 -> MEDIUM
            else -> LARGE
        }
    }
}

data class Position(val page: Int, val panel: Int = 0)

/** What is on screen: one or two [pages], and for [ViewMode.PANELS] the panel in [position]. */
data class Spread(val position: Position, val pages: List<Int>)

/** The page facts navigation depends on; may need I/O. */
interface PageInfo {
    suspend fun panelCount(page: Int): Int

    /** True for a double-page spread stored as one landscape image. */
    suspend fun isWide(page: Int): Boolean
}

/** Decides what comes next. In two-page mode the left page moves by one unless [stepByPairs]. */
class Navigator(
    private val pageCount: Int,
    private val mode: ViewMode,
    private val stepByPairs: Boolean,
    private val info: PageInfo,
) {
    private val last = pageCount - 1

    suspend fun resolve(position: Position): Spread {
        val page = position.page.coerceIn(0, last)
        return when (mode) {
            ViewMode.PANELS -> {
                val panel = position.panel.coerceIn(0, info.panelCount(page) - 1)
                Spread(Position(page, panel), listOf(page))
            }

            ViewMode.PAGE, ViewMode.SCROLL -> Spread(Position(page), listOf(page))
            ViewMode.TWO_PAGES -> {
                val left = if (page == last && canPair(page - 1)) page - 1 else page
                Spread(Position(left), if (canPair(left)) listOf(left, left + 1) else listOf(left))
            }
        }
    }

    /** Null at the end of the book. */
    suspend fun next(current: Spread): Spread? {
        val (page, panel) = current.position
        if (mode == ViewMode.PANELS && panel + 1 < info.panelCount(page)) {
            return resolve(Position(page, panel + 1))
        }
        if (current.pages.last() >= last) return null
        var target = page + if (mode == ViewMode.TWO_PAGES && stepByPairs) current.pages.size else 1
        var spread = resolve(Position(target))
        // Before a wide page the right-hand page would be repeated on its own; skip that.
        while (current.pages.containsAll(spread.pages)) spread = resolve(Position(++target))
        return spread
    }

    /** Null at the start of the book. */
    suspend fun previous(current: Spread): Spread? {
        val (page, panel) = current.position
        if (mode == ViewMode.PANELS && panel > 0) return resolve(Position(page, panel - 1))
        if (page == 0) return null
        if (mode != ViewMode.TWO_PAGES) return resolve(Position(page - 1, Int.MAX_VALUE))
        val wantsPair = stepByPairs || !canPair(page - 1)
        return resolve(Position(if (wantsPair && canPair(page - 2)) page - 2 else page - 1))
    }

    private suspend fun canPair(left: Int) =
        left >= 0 && left < last && !info.isWide(left) && !info.isWide(left + 1)
}
