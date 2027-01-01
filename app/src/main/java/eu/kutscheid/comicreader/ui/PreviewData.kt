package eu.kutscheid.comicreader.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import com.mikepenz.aboutlibraries.Libs
import eu.kutscheid.comicreader.FolderListing
import eu.kutscheid.comicreader.Storage
import eu.kutscheid.comicreader.StoredCopy
import eu.kutscheid.comicreader.UiState
import eu.kutscheid.comicreader.data.Book
import eu.kutscheid.comicreader.data.Folder
import eu.kutscheid.comicreader.data.FolderEntry
import eu.kutscheid.comicreader.reader.Frame
import eu.kutscheid.comicreader.reader.PageImage
import eu.kutscheid.comicreader.reader.Position
import eu.kutscheid.comicreader.reader.Spread
import eu.kutscheid.comicreader.reader.ViewMode

/** Sample content for the previews in this package; unused, and so stripped, in release builds. */
internal object PreviewData {
    private val uri = "content://preview/book".toUri()
    private val folder = Folder(uri, "root", "Comics")

    val book = Book("1", uri, "Sample comic, volume 1", pageCount = 24, position = Position(4))

    val library = UiState(
        recent = listOf(
            book,
            book.copy(
                key = "2", position = Position(0),
                title = "A comic with a very long title that needs more than one line to be shown",
            ),
        ) + (3..8).map {
            book.copy(
                key = "$it",
                position = Position(it * 3 - 1),
                title = "Sample comic, volume $it"
            )
        },
        folders = listOf(folder),
    )

    val listing = FolderListing(
        folder,
        listOf(
            FolderEntry.SubFolder(folder.copy(name = "Series")),
            FolderEntry.Comic(uri, "Volume 1.cbz"),
            FolderEntry.Comic(uri, "Volume 2.pdf"),
        ),
    )

    val storage = Storage(
        listOf(
            StoredCopy("1", "Sample comic, volume 1", 1_340_000_000),
            StoredCopy("2", null, 85_000_000)
        ),
        freeBytes = 23_000_000_000,
    )

    val libraries = Libs.Builder().withJson(
        """
        {
          "libraries": [
            {"uniqueId": "a:core", "name": "Sample Core", "artifactVersion": "1.2.0",
             "developers": [{"name": "Sample Author"}], "licenses": ["Apache-2.0"]},
            {"uniqueId": "b:ui", "name": "Sample UI", "artifactVersion": "3.0.1",
             "developers": [{"name": "Another Author"}], "licenses": ["Apache-2.0"]}
          ],
          "licenses": {
            "Apache-2.0": {"hash": "Apache-2.0", "name": "Apache License 2.0",
             "spdxId": "Apache-2.0", "url": "https://spdx.org/licenses/Apache-2.0.html"}
          }
        }
        """.trimIndent(),
    ).build()

    fun panelFrame() = Frame(Spread(Position(0, 1), listOf(0)), ViewMode.PANELS, listOf(page(0)))
    fun pageFrame() = Frame(Spread(Position(0), listOf(0)), ViewMode.PAGE, listOf(page(0)))
    fun scrollFrame() = Frame(Spread(Position(0), listOf(0)), ViewMode.SCROLL, listOf(page(0)))
    fun twoPageFrame() =
        Frame(Spread(Position(1), listOf(1, 2)), ViewMode.TWO_PAGES, listOf(page(1), page(2)))

    private fun page(index: Int): PageImage {
        val panels = listOf(
            RectF(0.05f, 0.03f, 0.48f, 0.47f), RectF(0.52f, 0.03f, 0.95f, 0.47f),
            RectF(0.05f, 0.5f, 0.95f, 0.97f),
        )
        val bitmap = createBitmap(600, 900)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 60f }
        canvas.drawColor(Color.WHITE)
        panels.forEachIndexed { i, p ->
            paint.color =
                Color.HSVToColor(floatArrayOf((index * 70f + i * 110f) % 360f, 0.4f, 0.9f))
            val box = RectF(p.left * 600, p.top * 900, p.right * 600, p.bottom * 900)
            canvas.drawRect(box, paint)
            paint.color = Color.BLACK
            canvas.drawText("${index + 1}.${i + 1}", box.left + 20, box.top + 70, paint)
        }
        return PageImage(index, bitmap, panels)
    }
}
