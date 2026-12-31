package eu.kutscheid.comicreader.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.system.Os
import android.util.Size
import org.apache.commons.compress.archivers.zip.ZipFile
import org.apache.commons.compress.archivers.zip.ZipMethod
import java.io.Closeable
import java.io.FileInputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Blocking, thread-safe access to the pages of a book. */
interface ComicSource : Closeable {
    val pageCount: Int
    fun pageSize(page: Int): Size
    fun render(page: Int): Bitmap

    companion object {
        /**
         * Detects the format from the content, as providers often report useless MIME types.
         * [file] must support random access; it is closed together with the source.
         */
        fun open(file: ParcelFileDescriptor): ComicSource = try {
            val bytes = ByteArray(1024)
            val n = Os.pread(file.fileDescriptor, bytes, 0, bytes.size, 0)
            val head = String(bytes, 0, max(0, n), Charsets.ISO_8859_1)
            when {
                head.startsWith("PK") -> CbzSource(file)
                "%PDF-" in head -> PdfSource(file)
                else -> throw UnsupportedComicException()
            }
        } catch (e: Exception) {
            file.close()
            throw e
        }
    }
}

class UnsupportedComicException(cause: Throwable? = null) :
    IOException("Not a readable CBZ or PDF file", cause)

/** GPU texture limit on older devices, and a cap that keeps several pages in memory at once. */
private const val MAX_SIDE = 4096
private const val MAX_PIXELS = 10_000_000

/** Uses Commons Compress because java.util.zip needs a path, which picked files do not have. */
private class CbzSource(private val file: ParcelFileDescriptor) : ComicSource {
    private val zip = try {
        ZipFile.builder()
            .setSeekableByteChannel(FileInputStream(file.fileDescriptor).channel)
            // Reading every local header would mean seeking through the whole file up front.
            .setIgnoreLocalFileHeader(true)
            .get()
    } catch (e: IOException) {
        throw UnsupportedComicException(e)
    }
    private val names = comicPageNames(
        zip.entries.asSequence().filter { !it.isDirectory }.map { it.name }.toList(),
    )
    private val sizes = arrayOfNulls<Size>(names.size)

    init {
        if (names.isEmpty()) throw UnsupportedComicException()
    }

    override val pageCount get() = names.size

    @Synchronized
    override fun pageSize(page: Int): Size = sizes[page] ?: run {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode(page, options)
        Size(options.outWidth, options.outHeight).also { sizes[page] = it }
    }

    @Synchronized
    override fun render(page: Int): Bitmap {
        val size = pageSize(page)
        var sample = 1
        while (max(size.width, size.height) / sample > MAX_SIDE ||
            size.width.toLong() * size.height / (sample * sample) > MAX_PIXELS
        ) sample *= 2
        return decode(page, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw IOException("Cannot decode ${names[page]}")
    }

    private fun decode(page: Int, options: BitmapFactory.Options): Bitmap? {
        val entry = zip.getEntry(names[page])
        // Others need decompressors that are not part of the app and would crash it.
        if (entry.method !in SUPPORTED_METHODS) throw IOException("Compression ${entry.method}")
        return zip.getInputStream(entry).buffered().use {
            BitmapFactory.decodeStream(it, null, options)
        }
    }

    @Synchronized
    override fun close() {
        zip.close()
        file.close()
    }

    private companion object {
        val SUPPORTED_METHODS =
            setOf(
                ZipMethod.STORED,
                ZipMethod.DEFLATED,
                ZipMethod.ENHANCED_DEFLATED,
                ZipMethod.BZIP2
            )
                .map { it.code }
    }
}

private class PdfSource(file: ParcelFileDescriptor) : ComicSource {
    private val renderer = PdfRenderer(file) // Takes ownership of the file.
    override val pageCount = renderer.pageCount

    init {
        if (pageCount == 0) {
            renderer.close()
            throw UnsupportedComicException()
        }
    }

    @Synchronized
    override fun pageSize(page: Int): Size =
        renderer.openPage(page).use { Size(it.width, it.height) }

    @Synchronized
    override fun render(page: Int): Bitmap = renderer.openPage(page).use {
        // Rendered well above screen size so that zoomed panels stay sharp.
        val scale = min(
            PDF_LONG_SIDE / max(it.width, it.height),
            sqrt(MAX_PIXELS.toFloat() / (it.width.toFloat() * it.height)),
        )
        val bitmap = Bitmap.createBitmap(
            max(1, (it.width * scale).roundToInt()),
            max(1, (it.height * scale).roundToInt()),
            Bitmap.Config.ARGB_8888,
        )
        bitmap.eraseColor(Color.WHITE)
        val matrix = Matrix().apply { setScale(scale, scale) }
        it.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bitmap
    }

    @Synchronized
    override fun close() = renderer.close()

    private companion object {
        const val PDF_LONG_SIDE = 3200f
    }
}
