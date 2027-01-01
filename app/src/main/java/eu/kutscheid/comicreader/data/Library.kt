package eu.kutscheid.comicreader.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.edit
import androidx.core.graphics.scale
import androidx.core.net.toUri
import eu.kutscheid.comicreader.reader.Position
import eu.kutscheid.comicreader.reader.ScreenClass
import eu.kutscheid.comicreader.reader.ViewMode
import org.json.JSONObject
import org.koin.core.annotation.Single
import java.io.File
import kotlin.math.min

/** Per-book choices. Small and large screens are separate so foldables keep both. */
data class BookSettings(
    val smallScreenMode: ViewMode = ViewMode.PANELS,
    val largeScreenMode: ViewMode = ViewMode.TWO_PAGES,
    val stepByPairs: Boolean = false,
) {
    fun mode(screen: ScreenClass): ViewMode {
        val mode = if (screen == ScreenClass.SMALL) smallScreenMode else largeScreenMode
        // Scrolling is not offered on every size; a whole page is the closest alternative.
        return if (mode in screen.modes) mode else ViewMode.PAGE
    }

    fun withMode(screen: ScreenClass, mode: ViewMode) =
        if (screen == ScreenClass.SMALL) copy(smallScreenMode = mode) else copy(largeScreenMode = mode)
}

data class Book(
    val key: String,
    val uri: Uri,
    val title: String,
    val pageCount: Int = 0,
    val position: Position = Position(0),
    val settings: BookSettings = BookSettings(),
    val lastOpened: Long = 0,
)

/** Remembers opened books with their settings and position, and the folders the user added. */
@Single
class Library(context: Context) {
    private val books = context.getSharedPreferences("books", Context.MODE_PRIVATE)
    private val folders = context.getSharedPreferences("folders", Context.MODE_PRIVATE)
    private val coverDir = File(context.filesDir, "covers").apply { mkdirs() }

    fun book(key: String): Book? = books.getString(key, null)?.let { parse(key, it) }

    fun recentBooks(): List<Book> = books.all
        .mapNotNull { (key, value) -> (value as? String)?.let { parse(key, it) } }
        .sortedByDescending { it.lastOpened }

    fun save(book: Book) {
        val json = JSONObject()
            .put("uri", book.uri.toString())
            .put("title", book.title)
            .put("pageCount", book.pageCount)
            .put("page", book.position.page)
            .put("panel", book.position.panel)
            .put("smallMode", book.settings.smallScreenMode.name)
            .put("largeMode", book.settings.largeScreenMode.name)
            .put("stepByPairs", book.settings.stepByPairs)
            .put("lastOpened", book.lastOpened)
        books.edit { putString(book.key, json.toString()) }
    }

    fun remove(book: Book) {
        books.edit { remove(book.key) }
        coverFile(book.key).delete()
    }

    fun coverFile(key: String) = File(coverDir, "$key.jpg")

    /** False also for the small covers that earlier versions stored. */
    fun hasCover(key: String): Boolean {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(coverFile(key).path, options)
        return options.outWidth > OLD_COVER_WIDTH
    }

    fun saveCover(key: String, page: Bitmap) {
        val width = min(COVER_WIDTH, page.width)
        val height =
            (page.height.toLong() * width / page.width).toInt().coerceIn(1, 2 * COVER_WIDTH)
        coverFile(key).outputStream().use {
            page.scale(width, height).compress(Bitmap.CompressFormat.JPEG, 85, it)
        }
    }

    fun folders(): List<Uri> = folders.all.keys.sorted().map { it.toUri() }
    fun addFolder(uri: Uri) = folders.edit { putBoolean(uri.toString(), true) }
    fun removeFolder(uri: Uri) = folders.edit { remove(uri.toString()) }

    private fun parse(key: String, text: String): Book {
        val json = JSONObject(text)
        val defaults = BookSettings()
        fun mode(name: String, default: ViewMode) =
            ViewMode.entries.find { it.name == json.optString(name) } ?: default
        return Book(
            key = key,
            uri = json.getString("uri").toUri(),
            title = json.getString("title"),
            pageCount = json.optInt("pageCount"),
            position = Position(json.optInt("page"), json.optInt("panel")),
            settings = BookSettings(
                smallScreenMode = mode("smallMode", defaults.smallScreenMode),
                largeScreenMode = mode("largeMode", defaults.largeScreenMode),
                stepByPairs = json.optBoolean("stepByPairs"),
            ),
            lastOpened = json.optLong("lastOpened"),
        )
    }

    private companion object {
        /** Enough for the large card on a phone. */
        const val COVER_WIDTH = 1000
        const val OLD_COVER_WIDTH = 300
    }
}
