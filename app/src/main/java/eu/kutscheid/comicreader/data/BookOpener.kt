package eu.kutscheid.comicreader.data

import android.net.Uri
import android.os.ParcelFileDescriptor
import eu.kutscheid.comicreader.download.Downloads
import org.koin.core.annotation.Single

/** A book with its open file, which whoever has this must close. */
class OpenedBook(val book: Book, val source: ComicSource)

/** Opens books, and keeps the one opened last until the reader takes it over. */
@Single
class BookOpener(
    private val documents: Documents,
    private val library: Library,
    private val downloads: Downloads,
) {
    private var opened: OpenedBook? = null

    /** Blocks while reading the file, and waits for its download if necessary. */
    suspend fun open(uri: Uri) {
        val key = documents.keyOf(uri)
        val title = documents.displayName(uri).substringBeforeLast('.')
        val file = documents.open(uri) ?: ParcelFileDescriptor.open(
            downloads.get(uri, title), ParcelFileDescriptor.MODE_READ_ONLY,
        )
        val source = ComicSource.open(file)
        val known = library.book(key) ?: Book(key, uri, title)
        keep(
            OpenedBook(
                Book(
                    key = key,
                    uri = uri,
                    title = title,
                    position = known.position,
                    settings = known.settings,
                    lastOpened = System.currentTimeMillis(),
                ),
                source,
            ),
        )
    }

    /** Null if [uri] was not opened, e.g. because the process was restarted since. */
    @Synchronized
    fun take(uri: Uri): OpenedBook? =
        opened?.takeIf { it.book.uri == uri }?.also { opened = null }

    @Synchronized
    private fun keep(book: OpenedBook) {
        opened?.source?.close() // Nobody wanted it, e.g. cancelled at the last moment.
        opened = book
    }
}
