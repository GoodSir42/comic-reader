package eu.kutscheid.comicreader.ui

import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import eu.kutscheid.comicreader.data.BookOpener
import eu.kutscheid.comicreader.data.BookSettings
import eu.kutscheid.comicreader.data.Library
import eu.kutscheid.comicreader.data.OpenedBook
import eu.kutscheid.comicreader.download.ReadyNotification
import eu.kutscheid.comicreader.navigation.NavEvent
import eu.kutscheid.comicreader.navigation.OpeningRoute
import eu.kutscheid.comicreader.navigation.ReaderRoute
import eu.kutscheid.comicreader.reader.Frame
import eu.kutscheid.comicreader.reader.ReaderSession
import eu.kutscheid.comicreader.reader.ScreenClass
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import java.io.IOException

private val log = Logger.withTag("ReaderViewModel")

data class ReaderUiState(
    val title: String = "",
    val pageCount: Int = 0,
    /** Null while the first page loads. */
    val frame: Frame? = null,
    val settings: BookSettings = BookSettings(),
    val screen: ScreenClass = ScreenClass.SMALL,
    val controlsVisible: Boolean = false,
    val settingsOpen: Boolean = false,
)

/** Reading one book. The actual work is done by a [ReaderSession]. */
@KoinViewModel
class ReaderViewModel(
    @InjectedParam route: ReaderRoute,
    @InjectedParam screen: ScreenClass,
    opener: BookOpener,
    private val library: Library,
    private val readyNotification: ReadyNotification,
    @Named("IODispatcher")
    private val ioDispatcher: CoroutineDispatcher,
    viewModelScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(viewModelScope) {
    private val uri = route.uri.toUri()

    private val _state = MutableStateFlow(ReaderUiState(screen = screen))
    val state = _state.asStateFlow()

    private val _navigation = Channel<NavEvent>(Channel.BUFFERED)
    val navigation = _navigation.receiveAsFlow()

    private val session = opener.take(uri)?.let { start(it, screen) }

    init {
        // The system killed the process in the background and now restores the screens.
        if (session == null) navigate(NavEvent.Replace(OpeningRoute(route.uri)))
    }

    private fun start(opened: OpenedBook, screen: ScreenClass): ReaderSession {
        val parent = viewModelScope.coroutineContext
        val session = ReaderSession(
            opened.book, opened.source, CoroutineScope(parent + SupervisorJob(parent[Job])),
            screen, ioDispatcher, onBookChanged = library::save,
        )
        _state.update { it.copy(pageCount = session.pageCount) }
        viewModelScope.launch {
            session.book.collect { book ->
                _state.update { it.copy(title = book.title, settings = book.settings) }
            }
        }
        viewModelScope.launch {
            session.frame.collect { frame -> _state.update { it.copy(frame = frame) } }
        }
        viewModelScope.launch { saveCover(session) }
        return session
    }

    fun next() {
        session?.next()
    }

    fun previous() {
        session?.previous()
    }

    fun goToPage(page: Int) {
        session?.goToPage(page)
    }

    fun updateSettings(settings: BookSettings) {
        session?.updateSettings(settings)
    }

    /** E.g. after folding or unfolding the device. */
    fun setScreen(screen: ScreenClass) {
        _state.update { it.copy(screen = screen) }
        session?.setScreen(screen)
    }

    fun toggleControls() = _state.update { it.copy(controlsVisible = !it.controlsVisible) }
    fun openSettings() = _state.update { it.copy(settingsOpen = true) }
    fun closeSettings() = _state.update { it.copy(settingsOpen = false) }

    /** The user sees the book, so there is no need to tell them any more that it is ready. */
    fun shown() {
        if (session != null) readyNotification.cancel(uri)
    }

    fun close() = navigate(NavEvent.Close())

    override fun onCleared() {
        session?.close()
    }

    private suspend fun saveCover(session: ReaderSession) {
        val key = session.book.value.key
        withContext(ioDispatcher) {
            if (library.hasCover(key)) return@withContext
            val cover = session.cover() ?: return@withContext
            try {
                library.saveCover(key, cover)
            } catch (e: IOException) {
                log.w(e) { "Cannot save cover" }
            }
        }
    }

    private fun navigate(event: NavEvent) {
        _navigation.trySend(event)
    }
}
