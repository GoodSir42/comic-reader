package eu.kutscheid.comicreader.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.reader.Frame
import eu.kutscheid.comicreader.reader.ReaderSession
import eu.kutscheid.comicreader.reader.ScreenClass
import eu.kutscheid.comicreader.reader.ViewMode
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme

/** Connects [ReaderContent] to an open book. */
@Composable
fun ReaderScreen(session: ReaderSession, screen: ScreenClass, onClose: () -> Unit) {
    val book by session.book.collectAsState()
    val frame by session.frame.collectAsState()
    var controls by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }

    BackHandler(onBack = onClose)
    Immersive(hideBars = !controls)
    ReaderContent(
        title = book.title,
        shown = frame,
        pageCount = session.pageCount,
        controls = controls,
        onNext = session::next,
        onPrevious = session::previous,
        onGoToPage = session::goToPage,
        onToggleControls = { controls = !controls },
        onOpenSettings = { settingsOpen = true },
        onClose = onClose,
    )
    if (settingsOpen) {
        SettingsSheet(
            book.settings, screen, session::updateSettings,
            onDismiss = { settingsOpen = false },
        )
    }
}

/** The page area with its controls; [shown] is null while the first page loads. */
@Composable
private fun ReaderContent(
    title: String,
    shown: Frame?,
    pageCount: Int,
    controls: Boolean,
    onNext: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onGoToPage: (Int) -> Unit = {},
    onToggleControls: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (shown == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        } else {
            val pages = pageLabel(shown, pageCount)
            val description = if (shown.mode == ViewMode.PANELS) {
                stringResource(
                    R.string.panel_progress, pages,
                    shown.spread.position.panel + 1, shown.images[0].panels.size,
                )
            } else {
                stringResource(R.string.page_description, pages)
            }
            val next = stringResource(R.string.next)
            val previous = stringResource(R.string.previous)
            val toggle = stringResource(R.string.toggle_controls)
            ComicCanvas(
                frame = shown,
                onNext = onNext,
                onPrevious = onPrevious,
                onToggleControls = onToggleControls,
                controlsVisible = controls,
                modifier = Modifier
                    .fillMaxSize()
                    .semantics {
                        contentDescription = description
                        customActions = listOf(
                            CustomAccessibilityAction(next) { onNext(); true },
                            CustomAccessibilityAction(previous) { onPrevious(); true },
                            CustomAccessibilityAction(toggle) { onToggleControls(); true },
                        )
                    },
            )
        }
        AnimatedVisibility(controls, Modifier.align(Alignment.TopCenter), fadeIn(), fadeOut()) {
            TopBar(title, onClose, onOpenSettings)
        }
        if (shown != null) {
            AnimatedVisibility(
                controls, Modifier.align(Alignment.BottomCenter), fadeIn(), fadeOut(),
            ) {
                PageBar(shown, pageCount, onGoToPage)
            }
        }
    }
}

/** Full screen without system bars, and no screen timeout while reading. */
@Composable
private fun Immersive(hideBars: Boolean) {
    val view = LocalView.current
    val window = LocalActivity.current?.window ?: return
    val controller = remember(window, view) { WindowCompat.getInsetsController(window, view) }
    LaunchedEffect(controller, hideBars) {
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        val bars = WindowInsetsCompat.Type.systemBars()
        if (hideBars) controller.hide(bars) else controller.show(bars)
    }
    DisposableEffect(controller, view) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@Preview(name = "Panel", device = PHONE)
@Composable
private fun ReaderPanelPreview() = ComicReaderTheme {
    ReaderContent("Sample", PreviewData.panelFrame(), pageCount = 12, controls = false)
}

@Preview(name = "Controls", device = PHONE)
@Composable
private fun ReaderControlsPreview() = ComicReaderTheme {
    ReaderContent("Sample", PreviewData.pageFrame(), pageCount = 12, controls = true)
}

@Preview(name = "Two pages", device = TABLET)
@Composable
private fun ReaderTwoPagesPreview() = ComicReaderTheme {
    ReaderContent("Sample", PreviewData.twoPageFrame(), pageCount = 12, controls = false)
}

@Preview(name = "Scrolling page", device = UNFOLDED)
@Composable
private fun ReaderScrollPreview() = ComicReaderTheme {
    ReaderContent("Sample", PreviewData.scrollFrame(), pageCount = 12, controls = false)
}

@Preview(name = "Loading", device = PHONE)
@Composable
private fun ReaderLoadingPreview() = ComicReaderTheme {
    ReaderContent("Sample", shown = null, pageCount = 12, controls = false)
}
