package eu.kutscheid.comicreader.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import eu.kutscheid.comicreader.data.Book
import eu.kutscheid.comicreader.data.Documents
import eu.kutscheid.comicreader.data.Folder
import eu.kutscheid.comicreader.data.Library
import eu.kutscheid.comicreader.navigation.FolderRoute
import eu.kutscheid.comicreader.navigation.NavEvent
import eu.kutscheid.comicreader.navigation.SettingsRoute
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.annotation.KoinViewModel
import org.koin.core.annotation.Named
import java.io.File

private val log = Logger.withTag("LibraryViewModel")

/** The file [cover] does not exist before the book was opened for the first time. */
data class ListedBook(val book: Book, val cover: File? = null)

data class LibraryUiState(
    val recent: List<ListedBook> = emptyList(),
    val folders: List<Folder> = emptyList(),
)

/** The lists of books and folders. */
@KoinViewModel
class LibraryViewModel(
    private val library: Library,
    private val documents: Documents,
    @Named("IODispatcher")
    private val ioDispatcher: CoroutineDispatcher,
    viewModelScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(viewModelScope) {
    private val _state = MutableStateFlow(LibraryUiState())
    val state = _state.asStateFlow()

    private val _navigation = Channel<NavEvent>(Channel.BUFFERED)
    val navigation = _navigation.receiveAsFlow()

    private var loading: Job? = null

    /** To be called whenever the library comes into view, as reading changes it. */
    fun refresh() {
        loading?.cancel()
        loading = viewModelScope.launch { _state.value = withContext(ioDispatcher) { load() } }
    }

    fun openPicked(uri: Uri) {
        documents.keepAccess(uri)
        openBook(uri)
    }

    fun openBook(uri: Uri) = navigate(NavEvent.OpenBook(uri.toString()))
    fun openFolder(folder: Folder) = navigate(NavEvent.To(folder.route()))
    fun openSettings() = navigate(NavEvent.To(SettingsRoute))

    fun removeBook(book: Book) = change {
        library.remove(book)
        documents.releaseAccess(book.uri)
        documents.deleteCopy(book.key)
    }

    fun addFolder(treeUri: Uri) = change {
        documents.keepAccess(treeUri)
        library.addFolder(treeUri)
    }

    fun removeFolder(folder: Folder) = change {
        library.removeFolder(folder.treeUri)
        documents.releaseAccess(folder.treeUri)
    }

    private fun change(block: () -> Unit) {
        viewModelScope.launch {
            withContext(ioDispatcher) { block() }
            refresh()
        }
    }

    private fun load() = LibraryUiState(
        recent = library.recentBooks().map { ListedBook(it, library.coverFile(it.key)) },
        folders = library.folders().map { uri ->
            try {
                documents.rootFolder(uri)
            } catch (e: Exception) {
                // Keep it listed so the user can see and remove it.
                log.w(e) { "Folder unavailable" }
                Folder(uri, "", uri.lastPathSegment ?: uri.toString())
            }
        },
    )

    private fun navigate(event: NavEvent) {
        _navigation.trySend(event)
    }
}

internal fun Folder.route() = FolderRoute(treeUri.toString(), documentId, name)
