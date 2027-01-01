package eu.kutscheid.comicreader.ui

import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import co.touchlab.kermit.Logger
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.data.BookOpener
import eu.kutscheid.comicreader.data.UnsupportedComicException
import eu.kutscheid.comicreader.download.Downloads
import eu.kutscheid.comicreader.navigation.NavEvent
import eu.kutscheid.comicreader.navigation.OpeningRoute
import eu.kutscheid.comicreader.navigation.ReaderRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel
import org.koin.core.annotation.Named

private val log = Logger.withTag("OpeningViewModel")

data class OpeningUiState(val downloading: Boolean = false)

/** Gets one book ready for the reader, which may include downloading it. */
@KoinViewModel
class OpeningViewModel(
    @InjectedParam route: OpeningRoute,
    opener: BookOpener,
    private val downloads: Downloads,
    @Named("IODispatcher")
    ioDispatcher: CoroutineDispatcher,
    viewModelScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(viewModelScope) {
    private val _state = MutableStateFlow(OpeningUiState())
    val state = _state.asStateFlow()

    private val _navigation = Channel<NavEvent>(Channel.BUFFERED)
    val navigation = _navigation.receiveAsFlow()

    private val opening = viewModelScope.launch {
        try {
            withContext(ioDispatcher) { opener.open(route.uri.toUri()) }
            navigate(NavEvent.Replace(ReaderRoute(route.uri, System.currentTimeMillis())))
        } catch (e: CancellationException) {
            // Still active if only the download was cancelled, from its notification.
            if (isActive) navigate(NavEvent.Close())
            throw e
        } catch (e: Exception) {
            // Besides IOException, providers and PdfRenderer throw SecurityException etc.
            log.w(e) { "Cannot open book" }
            val unsupported = e is UnsupportedComicException
            navigate(
                NavEvent.Close(if (unsupported) R.string.error_unsupported else R.string.error_open),
            )
        }
    }

    init {
        viewModelScope.launch {
            downloads.current.collect { _state.value = OpeningUiState(downloading = it != null) }
        }
    }

    fun cancel() {
        opening.cancel()
        downloads.cancel()
        navigate(NavEvent.Close())
    }

    private fun navigate(event: NavEvent) {
        _navigation.trySend(event)
    }
}
