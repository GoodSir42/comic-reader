package eu.kutscheid.comicreader.navigation

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import eu.kutscheid.comicreader.MainViewModel
import eu.kutscheid.comicreader.ui.FolderScreen
import eu.kutscheid.comicreader.ui.InfoScreen
import eu.kutscheid.comicreader.ui.LibraryScreen
import eu.kutscheid.comicreader.ui.OpeningScreen
import eu.kutscheid.comicreader.ui.ReaderScreen
import eu.kutscheid.comicreader.ui.SettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** All screens of the app, and the messages they leave behind. */
@Composable
fun AppNavigation(mainViewModel: MainViewModel) {
    val backStack = rememberNavBackStack(LibraryRoute)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current

    fun navigate(from: NavKey?, event: NavEvent) {
        val message = (event as? NavEvent.Close)?.message
        if (message != null) scope.launch { snackbar.showSnackbar(resources.getString(message)) }
        backStack.navigate(from, event)
    }

    NavigationEffect(mainViewModel.navigation) { navigate(null, it) }
    Box {
        NavDisplay(
            backStack = backStack,
            onBack = { backStack.removeLastOrNull() },
            sceneStrategies = remember { listOf(OverlayStrategy()) },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                // Each entry gets its own view model, which ends with it.
                rememberViewModelStoreNavEntryDecorator(),
            ),
            transitionSpec = { fade() },
            popTransitionSpec = { fade() },
            predictivePopTransitionSpec = { fade() },
            entryProvider = entryProvider {
                entry<LibraryRoute> { LibraryScreen({ event -> navigate(it, event) }) }
                entry<FolderRoute> { FolderScreen(it, { event -> navigate(it, event) }) }
                entry<OpeningRoute>(metadata = OverlayStrategy.metadata) {
                    OpeningScreen(it, { event -> navigate(it, event) })
                }
                entry<ReaderRoute> { ReaderScreen(it) { event -> navigate(it, event) } }
                entry<SettingsRoute> { SettingsScreen({ event -> navigate(it, event) }) }
                entry<LicensesRoute> { InfoScreen { navigate(it, NavEvent.Close()) } }
            },
        )
        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding(),
        )
    }
}

private fun fade(): ContentTransform = fadeIn(tween(200)) togetherWith fadeOut(tween(200))

/** Consumes the one-time [events] of a view model while its screen is shown. */
@Composable
internal fun NavigationEffect(events: Flow<NavEvent>, onEvent: (NavEvent) -> Unit) {
    val handle by rememberUpdatedState(onEvent)
    LaunchedEffect(events) {
        // Without a dispatch, as an event on its way would be lost when the screen goes away.
        withContext(Dispatchers.Main.immediate) { events.collect { handle(it) } }
    }
}
