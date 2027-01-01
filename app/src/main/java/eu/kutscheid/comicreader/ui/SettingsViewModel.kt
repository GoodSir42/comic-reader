package eu.kutscheid.comicreader.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.kutscheid.comicreader.data.Documents
import eu.kutscheid.comicreader.data.Library
import eu.kutscheid.comicreader.navigation.LicensesRoute
import eu.kutscheid.comicreader.navigation.NavEvent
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
import org.koin.core.annotation.KoinViewModel
import org.koin.core.annotation.Named

/** A remote book that was copied to the device; [title] is null if it is no longer listed. */
data class StoredCopy(val key: String, val title: String?, val bytes: Long)

data class Storage(val copies: List<StoredCopy>, val freeBytes: Long)

data class SettingsUiState(
    /** Null until loaded. */
    val storage: Storage? = null,
    /** Asking the user whether to delete all copies. */
    val confirmingClear: Boolean = false,
)

/** The storage used by downloaded books, which is all there is to set for the whole app. */
@KoinViewModel
class SettingsViewModel(
    private val documents: Documents,
    private val library: Library,
    @Named("IODispatcher")
    private val ioDispatcher: CoroutineDispatcher,
    viewModelScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(viewModelScope) {
    private val _state = MutableStateFlow(SettingsUiState())
    val state = _state.asStateFlow()

    private val _navigation = Channel<NavEvent>(Channel.BUFFERED)
    val navigation = _navigation.receiveAsFlow()

    init {
        updateStorage {}
    }

    fun delete(copy: StoredCopy) = updateStorage { documents.deleteCopy(copy.key) }

    fun askToClear() = _state.update { it.copy(confirmingClear = true) }
    fun dismissClear() = _state.update { it.copy(confirmingClear = false) }

    fun clear() {
        dismissClear()
        updateStorage { documents.deleteAllCopies() }
    }

    fun openLicenses() = navigate(NavEvent.To(LicensesRoute))
    fun close() = navigate(NavEvent.Close())

    private fun updateStorage(change: () -> Unit) {
        viewModelScope.launch {
            val storage = withContext(ioDispatcher) {
                change()
                val copies = documents.copies()
                    .map { [key, bytes] -> StoredCopy(key, library.book(key)?.title, bytes) }
                Storage(copies.sortedByDescending { it.bytes }, documents.freeSpace())
            }
            _state.update { it.copy(storage = storage) }
        }
    }

    private fun navigate(event: NavEvent) {
        _navigation.trySend(event)
    }
}
