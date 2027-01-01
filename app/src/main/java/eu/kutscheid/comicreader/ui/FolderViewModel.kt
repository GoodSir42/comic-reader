package eu.kutscheid.comicreader.ui

import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import co.touchlab.kermit.Logger
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.data.Documents
import eu.kutscheid.comicreader.data.Folder
import eu.kutscheid.comicreader.data.FolderEntry
import eu.kutscheid.comicreader.navigation.FolderRoute
import eu.kutscheid.comicreader.navigation.NavEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel
import org.koin.core.annotation.Named

private val log = Logger.withTag("FolderViewModel")

/** [entries] is null until loaded. */
data class FolderUiState(val name: String, val entries: List<FolderEntry>? = null)

/** The content of one folder. */
@KoinViewModel
class FolderViewModel(
    @InjectedParam route: FolderRoute,
    private val documents: Documents,
    @Named("IODispatcher")
    private val ioDispatcher: CoroutineDispatcher,
    viewModelScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(viewModelScope) {
    private val _state = MutableStateFlow(FolderUiState(route.name))
    val state = _state.asStateFlow()

    private val _navigation = Channel<NavEvent>(Channel.BUFFERED)
    val navigation = _navigation.receiveAsFlow()

    init {
        val folder = Folder(route.treeUri.toUri(), route.documentId, route.name)
        viewModelScope.launch {
            try {
                val entries = withContext(ioDispatcher) { documents.list(folder) }
                _state.update { it.copy(entries = entries) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.w(e) { "Cannot list folder" }
                navigate(NavEvent.Close(R.string.error_folder))
            }
        }
    }

    fun open(entry: FolderEntry) = navigate(
        when (entry) {
            is FolderEntry.SubFolder -> NavEvent.To(entry.folder.route())
            is FolderEntry.Comic -> NavEvent.OpenBook(entry.uri.toString())
        },
    )

    fun close() = navigate(NavEvent.Close())

    private fun navigate(event: NavEvent) {
        _navigation.trySend(event)
    }
}
