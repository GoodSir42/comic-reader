package eu.kutscheid.comicreader

import androidx.lifecycle.ViewModel
import eu.kutscheid.comicreader.download.Downloads
import eu.kutscheid.comicreader.navigation.NavEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import org.koin.core.annotation.KoinViewModel

/** Opens books for reasons outside the app's screens. It has nothing to show, and so no state. */
@KoinViewModel
class MainViewModel(
    downloads: Downloads,
    viewModelScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(viewModelScope) {
    private val _navigation = Channel<NavEvent>(Channel.BUFFERED)
    val navigation = _navigation.receiveAsFlow()

    init {
        // A download that went on after the app was closed.
        downloads.current.value?.let { openBook(it.uri.toString()) }
    }

    /** E.g. from the notification of a finished download. */
    fun openBook(uri: String) {
        _navigation.trySend(NavEvent.OpenBook(uri))
    }
}
