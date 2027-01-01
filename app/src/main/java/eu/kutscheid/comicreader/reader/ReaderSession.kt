package eu.kutscheid.comicreader.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import co.touchlab.kermit.Logger
import eu.kutscheid.comicreader.data.Book
import eu.kutscheid.comicreader.data.BookSettings
import eu.kutscheid.comicreader.data.ComicSource
import eu.kutscheid.comicreader.panels.PanelDetector
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Named
import kotlin.math.max

private val log = Logger.withTag("ReaderSession")

/** A decoded page; [panels] are fractions (0..1) of the page size, in reading order. */
class PageImage(val index: Int, val bitmap: Bitmap, val panels: List<RectF>)

/** Everything needed to draw one reading position. */
class Frame(val spread: Spread, val mode: ViewMode, val images: List<PageImage>) {
    /** The panel to focus on, or null if whole pages are shown. */
    val panel: RectF?
        get() = if (mode == ViewMode.PANELS) images[0].panels[spread.position.panel] else null
}

/** An open book. Main-thread only; page work happens on [ioDispatcher]. */
class ReaderSession(
    book: Book,
    private val source: ComicSource,
    private val scope: CoroutineScope,
    private var screen: ScreenClass,
    @Named("IODispatcher")
    private val ioDispatcher: CoroutineDispatcher,
    private val onBookChanged: (Book) -> Unit,
) {
    private val _book = MutableStateFlow(book)
    val book: StateFlow<Book> = _book.asStateFlow()

    private val _frame = MutableStateFlow<Frame?>(null)
    val frame: StateFlow<Frame?> = _frame.asStateFlow()

    val pageCount = source.pageCount

    // Handled strictly one after the other, so quick taps can neither race nor get lost.
    private val commands = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    // Access-ordered: the least recently used page is evicted first.
    private val cache = LinkedHashMap<Int, Deferred<PageImage>>(8, 0.75f, true)

    private val pageInfo = object : PageInfo {
        override suspend fun panelCount(page: Int) = image(page).await().panels.size
        override suspend fun isWide(page: Int) = withContext(ioDispatcher) {
            // An unreadable page counts as a normal one; rendering reports the problem.
            runCatching { source.pageSize(page) }.getOrNull()?.let { it.width > it.height } == true
        }
    }

    init {
        scope.launch {
            update(book.copy(pageCount = pageCount))
            show(navigator().resolve(book.position))
            for (command in commands) command()
        }
    }

    /** The first page, or null if it cannot be read. */
    suspend fun cover(): Bitmap? {
        // Does not hold up the page to be read.
        val shown = frame.first { it != null }!!.images.first()
        if (shown.index == 0) return shown.bitmap
        return withContext(ioDispatcher) {
            try {
                source.render(0)
            } catch (e: Exception) {
                log.w(e) { "No cover" } // E.g. closed in the meantime.
                null
            }
        }
    }

    fun next() = navigate { navigator, current -> navigator.next(current) }
    fun previous() = navigate { navigator, current -> navigator.previous(current) }
    fun goToPage(page: Int) = navigate { navigator, _ -> navigator.resolve(Position(page)) }

    /** E.g. after folding or unfolding the device. */
    fun setScreen(newScreen: ScreenClass) {
        if (newScreen == screen) return
        screen = newScreen
        relayout()
    }

    fun updateSettings(settings: BookSettings) {
        update(_book.value.copy(settings = settings))
        relayout()
    }

    /** Stops all work and closes the file without blocking the caller. */
    fun close() {
        scope.cancel()
        // Outlives the session's own scope, but only for a moment.
        CoroutineScope(ioDispatcher).launch { source.close() }
    }

    private fun navigate(target: suspend (Navigator, Spread) -> Spread?) {
        commands.trySend {
            val spread = target(navigator(), _frame.value!!.spread)
            if (spread != null) {
                show(spread)
                update(_book.value.copy(position = _frame.value!!.spread.position))
            }
        }
    }

    /**
     * Shows the reading position in the current mode. The stored position stays as it is: a pair
     * may have to start a page earlier and has no panel, but going back must not lose either.
     */
    private fun relayout() {
        commands.trySend { show(navigator().resolve(_book.value.position)) }
    }

    private fun mode() = _book.value.settings.mode(screen)

    private fun navigator() =
        Navigator(pageCount, mode(), _book.value.settings.stepByPairs, pageInfo)

    private suspend fun show(spread: Spread) {
        val mode = mode()
        val images = spread.pages.map { image(it) }.awaitAll()
        val panels = images[0].panels.size
        val safe = spread.copy(
            position = spread.position.copy(panel = spread.position.panel.coerceIn(0, panels - 1)),
        )
        _frame.value = Frame(safe, mode, images)
        for (page in listOf(spread.pages.last() + 1, spread.pages.first() - 1)) {
            // cache next page
            if (page in 0 until pageCount) image(page)
        }
    }

    private fun update(book: Book) {
        _book.value = book
        onBookChanged(book)
    }

    private fun image(page: Int): Deferred<PageImage> {
        cache[page]?.let { return it }
        val image = scope.async(ioDispatcher) { load(page) }
        cache[page] = image
        while (cache.size > CACHED_PAGES) {
            cache.remove(cache.keys.first())
        }
        return image
    }

    private fun load(page: Int): PageImage = try {
        val bitmap = source.render(page)
        bitmap.setHasMipMap(true) // Smooth when shown smaller than decoded.
        PageImage(page, bitmap, detectPanels(bitmap))
    } catch (e: Exception) {
        log.w(e) { "Cannot show page $page" }
        PageImage(page, errorPage(page), listOf(RectF(0f, 0f, 1f, 1f)))
    }

    private companion object {
        const val CACHED_PAGES = 5
    }
}

private const val DETECTION_SIDE = 1000

fun detectPanels(bitmap: Bitmap): List<RectF> {
    val factor = DETECTION_SIDE.toFloat() / max(bitmap.width, bitmap.height)
    val small = if (factor < 1f) {
        bitmap.scale(
            max(1, (bitmap.width * factor).toInt()), max(1, (bitmap.height * factor).toInt()),
        )
    } else {
        bitmap
    }
    val w = small.width
    val h = small.height
    val pixels = IntArray(w * h)
    small.getPixels(pixels, 0, w, 0, 0, w, h)
    for (i in pixels.indices) {
        val c = pixels[i]
        // Transparent areas are drawn on black, so they count as black here too.
        val luma = Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114
        pixels[i] = (luma / 1000 * Color.alpha(c) / 255).coerceIn(0, 255)
    }
    return PanelDetector.detect(pixels, w, h).map {
        RectF(
            it.left.toFloat() / w, it.top.toFloat() / h,
            it.right.toFloat() / w, it.bottom.toFloat() / h,
        )
    }
}

private fun errorPage(page: Int): Bitmap {
    val bitmap = createBitmap(800, 1200)
    bitmap.eraseColor(Color.DKGRAY)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 120f
        textAlign = Paint.Align.CENTER
    }
    Canvas(bitmap).drawText("⚠ ${page + 1}", 400f, 640f, paint)
    return bitmap
}
