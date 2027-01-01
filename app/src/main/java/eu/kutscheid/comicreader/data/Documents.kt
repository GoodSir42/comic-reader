package eu.kutscheid.comicreader.data

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import co.touchlab.kermit.Logger
import org.koin.core.annotation.Single
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest

private val log = Logger.withTag("Documents")

data class Folder(val treeUri: Uri, val documentId: String, val name: String)

sealed interface FolderEntry {
    val name: String

    data class SubFolder(val folder: Folder) : FolderEntry {
        override val name get() = folder.name
    }

    data class Comic(val uri: Uri, override val name: String) : FolderEntry
}

/** Storage Access Framework helpers. All functions block. */
@Single
class Documents(private val context: Context) {
    private val resolver = context.contentResolver
    private val cacheDir = File(context.cacheDir, "books")

    /** Keeps access beyond this session, as far as the provider allows it. */
    fun keepAccess(uri: Uri) {
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            log.i(e) { "Provider only grants temporary access" }
        }
    }

    fun releaseAccess(uri: Uri) {
        try {
            resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Nothing persisted, e.g. a book that was opened through a folder.
        }
    }

    /** Same document, same key, whether it was picked directly or found through a folder. */
    fun keyOf(uri: Uri): String {
        val id = if (DocumentsContract.isDocumentUri(context, uri)) {
            "${uri.authority}/${DocumentsContract.getDocumentId(uri)}"
        } else {
            uri.toString()
        }
        return MessageDigest.getInstance("SHA-256").digest(id.toByteArray())
            .take(16).joinToString("") { "%02x".format(it) }
    }

    fun displayName(uri: Uri): String =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.string(OpenableColumns.DISPLAY_NAME) else null
        } ?: uri.lastPathSegment ?: uri.toString()

    fun rootFolder(treeUri: Uri): Folder {
        val id = DocumentsContract.getTreeDocumentId(treeUri)
        val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
        return Folder(treeUri, id, displayName(documentUri))
    }

    fun list(folder: Folder): List<FolderEntry> {
        val children =
            DocumentsContract.buildChildDocumentsUriUsingTree(folder.treeUri, folder.documentId)
        val columns =
            arrayOf(
                Document.COLUMN_DOCUMENT_ID,
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE
            )
        val entries = mutableListOf<FolderEntry>()
        val cursor = resolver.query(children, columns, null, null, null)
            ?: throw IOException("Folder is not available")
        cursor.use {
            while (it.moveToNext()) {
                val id = it.string(Document.COLUMN_DOCUMENT_ID) ?: continue
                val name = it.string(Document.COLUMN_DISPLAY_NAME) ?: continue
                val mime = it.string(Document.COLUMN_MIME_TYPE)
                if (mime == Document.MIME_TYPE_DIR) {
                    entries += FolderEntry.SubFolder(Folder(folder.treeUri, id, name))
                } else if (mime == "application/pdf" ||
                    name.substringAfterLast('.', "").lowercase() in setOf("cbz", "pdf")
                ) {
                    val uri = DocumentsContract.buildDocumentUriUsingTree(folder.treeUri, id)
                    entries += FolderEntry.Comic(uri, name)
                }
            }
        }
        return entries.sortedWith(
            compareBy<FolderEntry> { it is FolderEntry.Comic }.thenBy(NaturalOrder) { it.name },
        )
    }

    /**
     * Opens the document for random access, which both Zip and PDF need. Files on the device are
     * read in place; for anything else, e.g. from a cloud provider, this needs an unchanged copy.
     * Returns null if there is none, see [download].
     */
    fun open(uri: Uri): ParcelFileDescriptor? {
        if (uri.authority in LOCAL_PROVIDERS) {
            val file = resolver.openFileDescriptor(uri, "r")
                ?: throw FileNotFoundException(uri.toString())
            if (isSeekable(file)) {
                deleteCopy(keyOf(uri)) // Earlier versions copied local files, too.
                return file
            }
            file.close()
        }
        val version = version(uri) ?: return null
        val copy = File(cacheDir, "${keyOf(uri)}-$version")
        if (!copy.exists()) return null
        copy.setLastModified(System.currentTimeMillis())
        return ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun isSeekable(file: ParcelFileDescriptor) = try {
        Os.lseek(file.fileDescriptor, 0, OsConstants.SEEK_SET)
        true
    } catch (_: ErrnoException) {
        false
    }

    /** Size in bytes of each cached copy by book key. */
    fun copies(): Map<String, Long> = cacheDir.listFiles().orEmpty()
        .groupBy { it.name.substringBefore('-').substringBefore('.') }
        .mapValues { [_, files] -> files.sumOf { it.length() } }

    fun deleteCopy(key: String) {
        cacheDir.listFiles { f -> f.name.startsWith(key) }?.forEach { it.delete() }
    }

    fun deleteAllCopies() {
        cacheDir.listFiles()?.forEach { it.delete() }
    }

    fun freeSpace(): Long = context.cacheDir.usableSpace

    /**
     * Copies the document to the cache. [onProgress] is called regularly with the bytes copied so
     * far and the size, if known; it may throw to stop.
     */
    fun download(uri: Uri, onProgress: (Long, Long?) -> Unit): File {
        val key = keyOf(uri)
        val version = version(uri)
        cacheDir.mkdirs()
        cacheDir.listFiles { f -> f.name.startsWith(key) || f.name.endsWith(".part") }
            ?.forEach { it.delete() }
        trimCache()
        // Not shared with a stopped download that is still about to clean up.
        val part = File.createTempFile("$key.", ".part", cacheDir)
        val total = size(uri)
        try {
            val input = resolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())
            input.use { from ->
                part.outputStream().use { to ->
                    val buffer = ByteArray(1 shl 17)
                    var copied = 0L
                    while (true) {
                        onProgress(copied, total)
                        val n = from.read(buffer)
                        if (n < 0) break
                        to.write(buffer, 0, n)
                        copied += n
                    }
                    onProgress(copied, total) // May have been stopped during the last read.
                    // A provider that fails halfway often just ends the stream.
                    if (total != null && copied < total) throw IOException("Incomplete download")
                }
            }
            val target = File(cacheDir, "$key-${version ?: "unversioned"}")
            if (!part.renameTo(target)) throw IOException("Cannot store book")
            return target
        } finally {
            part.delete()
        }
    }

    private fun size(uri: Uri): Long? =
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) it.string(OpenableColumns.SIZE)?.toLongOrNull() else null
        }?.takeIf { it > 0 }

    /** Size and modification time as far as known, or null if the provider reports neither. */
    private fun version(uri: Uri): String? = try {
        resolver.query(
            uri, arrayOf(Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED), null, null, null,
        )?.use {
            if (!it.moveToFirst()) return null
            val size = it.string(Document.COLUMN_SIZE)?.toLongOrNull() ?: 0
            val modified = it.string(Document.COLUMN_LAST_MODIFIED)?.toLongOrNull() ?: 0
            if (size > 0 || modified > 0) "$size-$modified" else null
        }
    } catch (_: IllegalArgumentException) {
        null
    }

    /** By name, as providers may ignore which columns were asked for, and in what order. */
    private fun Cursor.string(column: String): String? {
        val index = getColumnIndex(column)
        return if (index < 0) null else getString(index)
    }

    /** Drops the least recently read copies beyond the limit. */
    private fun trimCache() {
        var total = 0L
        cacheDir.listFiles()?.sortedByDescending { it.lastModified() }?.forEach {
            total += it.length()
            if (total > CACHE_LIMIT) it.delete()
        }
    }

    private companion object {
        /** Single comics can exceed a gigabyte, so this has to leave room for a few of them. */
        const val CACHE_LIMIT = 4L shl 30

        /** Android's own providers for storage on the device, including SD cards. */
        val LOCAL_PROVIDERS = setOf(
            "com.android.externalstorage.documents",
            "com.android.providers.downloads.documents",
            "com.android.providers.media.documents",
        )
    }
}
