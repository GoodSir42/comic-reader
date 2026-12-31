package eu.kutscheid.comicreader

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import eu.kutscheid.comicreader.data.Book
import eu.kutscheid.comicreader.data.ComicSource
import eu.kutscheid.comicreader.data.Documents
import eu.kutscheid.comicreader.data.Folder
import eu.kutscheid.comicreader.data.FolderEntry
import eu.kutscheid.comicreader.data.Library
import eu.kutscheid.comicreader.data.UnsupportedComicException
import eu.kutscheid.comicreader.reader.ReaderSession
import eu.kutscheid.comicreader.reader.ScreenClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class FolderListing(val folder: Folder, val entries: List<FolderEntry>?)

/** A remote book that was copied to the device; [title] is null if it is no longer listed. */
data class StoredCopy(val key: String, val title: String?, val bytes: Long)

data class Storage(val copies: List<StoredCopy>, val freeBytes: Long)

data class UiState(
    val recent: List<Book> = emptyList(),
    val folders: List<Folder> = emptyList(),
    /** Folders the user has navigated into; the last one is shown. */
    val folderPath: List<FolderListing> = emptyList(),
    val opening: Boolean = false,
    /** Null until loaded. */
    val storage: Storage? = null,
    val reader: ReaderSession? = null,
    @StringRes val error: Int? = null,
)

class AppViewModel(
    application: Application,
    private val savedState: SavedStateHandle,
) : AndroidViewModel(application) {
    private val documents = Documents(application)
    private val library = Library(application)
    private var openJob: Job? = null
    private var screen = ScreenClass.SMALL

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    init {
        refreshLibrary()
        // Return to the open book after the system killed the process in the background.
        savedState.get<String>(OPEN_BOOK)?.let { open(it.toUri()) }
    }

    fun setScreen(newScreen: ScreenClass) {
        screen = newScreen
        _state.value.reader?.setScreen(newScreen)
    }

    fun openPicked(uri: Uri) {
        persistAccess(uri)
        open(uri)
    }

    fun open(uri: Uri) {
        if (_state.value.opening) return
        _state.update { it.copy(opening = true, error = null) }
        openJob = viewModelScope.launch {
            var source: ComicSource? = null
            try {
                val book = withContext(Dispatchers.IO) {
                    val key = documents.keyOf(uri)
                    source = ComicSource.open(documents.open(uri) { ensureActive() })
                    val known = library.book(key)
                    Book(
                        key = key,
                        uri = uri,
                        title = documents.displayName(uri).substringBeforeLast('.'),
                        position = known?.position ?: Book(key, uri, "").position,
                        settings = known?.settings ?: Book(key, uri, "").settings,
                        lastOpened = System.currentTimeMillis(),
                    )
                }
                val parent = viewModelScope.coroutineContext
                val scope = CoroutineScope(parent + SupervisorJob(parent[Job]))
                val session =
                    ReaderSession(book, source!!, scope, screen, onBookChanged = library::save)
                source = null // Now owned by the session.
                savedState[OPEN_BOOK] = uri.toString()
                _state.update { it.copy(opening = false, reader = session) }
                saveCover(session)
            } catch (e: CancellationException) {
                closeInBackground(source)
                throw e
            } catch (e: Exception) {
                // Besides IOException, providers and PdfRenderer throw SecurityException etc.
                Log.w(TAG, "Cannot open book", e)
                closeInBackground(source)
                savedState.remove<String>(OPEN_BOOK)
                val unsupported = e is UnsupportedComicException
                val message = if (unsupported) R.string.error_unsupported else R.string.error_open
                _state.update { it.copy(opening = false, error = message) }
            }
        }
    }

    fun cancelOpening() {
        openJob?.cancel()
        savedState.remove<String>(OPEN_BOOK)
        _state.update { it.copy(opening = false) }
    }

    @OptIn(DelicateCoroutinesApi::class)
    fun closeReader() {
        val session = _state.value.reader ?: return
        session.close(GlobalScope)
        savedState.remove<String>(OPEN_BOOK)
        _state.update { it.copy(reader = null) }
        refreshLibrary()
    }

    fun coverFile(book: Book): File = library.coverFile(book.key)

    fun removeBook(book: Book) {
        library.remove(book)
        releaseAccess(book.uri)
        refreshLibrary()
        deleteCopies { documents.deleteCopy(book.key) }
    }

    fun loadStorage() = deleteCopies {}
    fun deleteCopy(copy: StoredCopy) = deleteCopies { documents.deleteCopy(copy.key) }
    fun deleteAllCopies() = deleteCopies { documents.deleteAllCopies() }

    private fun deleteCopies(delete: () -> Unit) {
        viewModelScope.launch {
            val storage = withContext(Dispatchers.IO) {
                delete()
                val copies = documents.copies()
                    .map { [key, bytes] -> StoredCopy(key, library.book(key)?.title, bytes) }
                Storage(copies.sortedByDescending { it.bytes }, documents.freeSpace())
            }
            _state.update { it.copy(storage = storage) }
        }
    }

    fun addFolder(treeUri: Uri) {
        persistAccess(treeUri)
        library.addFolder(treeUri)
        refreshLibrary()
    }

    fun removeFolder(folder: Folder) {
        library.removeFolder(folder.treeUri)
        releaseAccess(folder.treeUri)
        refreshLibrary()
    }

    fun enterFolder(folder: Folder) {
        _state.update { it.copy(folderPath = it.folderPath + FolderListing(folder, null)) }
        viewModelScope.launch {
            try {
                val entries = withContext(Dispatchers.IO) { documents.list(folder) }
                _state.update { state ->
                    state.copy(
                        folderPath = state.folderPath.map {
                            if (it.folder == folder) it.copy(entries = entries) else it
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cannot list folder", e)
                _state.update { state ->
                    state.copy(
                        folderPath = state.folderPath.filter { it.folder != folder },
                        error = R.string.error_folder,
                    )
                }
            }
        }
    }

    fun leaveFolder() = _state.update { it.copy(folderPath = it.folderPath.dropLast(1)) }

    fun errorShown() = _state.update { it.copy(error = null) }

    @OptIn(DelicateCoroutinesApi::class)
    override fun onCleared() {
        _state.value.reader?.close(GlobalScope)
    }

    private fun refreshLibrary() {
        viewModelScope.launch {
            val [recent, folders] = withContext(Dispatchers.IO) {
                library.recentBooks() to library.folders().map { uri ->
                    try {
                        documents.rootFolder(uri)
                    } catch (e: Exception) {
                        // Keep it listed so the user can see and remove it.
                        Log.w(TAG, "Folder unavailable", e)
                        Folder(uri, "", uri.lastPathSegment ?: uri.toString())
                    }
                }
            }
            _state.update { it.copy(recent = recent, folders = folders) }
        }
    }

    private suspend fun saveCover(session: ReaderSession) {
        val key = session.book.value.key
        if (library.coverFile(key).exists()) return
        val frame = session.frame.first { it != null }!!
        val first = frame.images.first()
        if (first.index != 0) return
        withContext(Dispatchers.IO) {
            try {
                library.saveCover(key, first.bitmap)
            } catch (e: java.io.IOException) {
                Log.w(TAG, "Cannot save cover", e)
            }
        }
    }

    @OptIn(DelicateCoroutinesApi::class)
    private fun closeInBackground(source: ComicSource?) {
        if (source != null) GlobalScope.launch(Dispatchers.IO) { source.close() }
    }

    private fun persistAccess(uri: Uri) {
        try {
            getApplication<Application>().contentResolver
                .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            Log.i(TAG, "Provider only grants temporary access", e)
        }
    }

    private fun releaseAccess(uri: Uri) {
        try {
            getApplication<Application>().contentResolver
                .releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Nothing persisted, e.g. a book that was opened through a folder.
        }
    }

    private companion object {
        const val TAG = "AppViewModel"
        const val OPEN_BOOK = "openBook"
    }
}
