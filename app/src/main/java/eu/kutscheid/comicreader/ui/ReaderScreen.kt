package eu.kutscheid.comicreader.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSliderState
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.data.BookSettings
import eu.kutscheid.comicreader.reader.Frame
import eu.kutscheid.comicreader.reader.ReaderSession
import eu.kutscheid.comicreader.reader.ScreenClass
import eu.kutscheid.comicreader.reader.ViewMode
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme
import kotlin.math.roundToInt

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

@Composable
private fun TopBar(title: String, onClose: () -> Unit, onSettings: () -> Unit) {
    Surface(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClose) {
                Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
            }
            Text(
                title, Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
            )
            IconButton(onSettings) {
                Icon(painterResource(R.drawable.ic_tune), stringResource(R.string.book_settings))
            }
        }
    }
}

@Composable
internal fun PageBar(frame: Frame, pageCount: Int, onGoTo: (Int) -> Unit) {
    val page = frame.spread.position.page
    var dragged by remember(page) { mutableStateOf<Float?>(null) }
    Surface(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                )
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val target = dragged?.roundToInt()
            Text(
                if (target == null) pageLabel(frame, pageCount)
                else stringResource(R.string.page_progress, target + 1, pageCount),
            )
            if (pageCount > 1) {
                // The state keeps its own value: it follows neither the finger nor the page by itself.
                val state = rememberSliderState(
                    value = page.toFloat(),
                    trackRange = 0f..(pageCount - 1).toFloat()
                )
                LaunchedEffect(state, page) {
                    if (!state.isDragging) state.value = page.toFloat()
                }
                Slider(
                    state = state,
                    onValueChange = {
                        dragged = it
                        state.value = it
                    },
                    onValueChangeFinished = {
                        // Stays on the chosen page while that is loading.
                        val chosen = state.value.roundToInt()
                        state.value = chosen.toFloat()
                        dragged = null
                        onGoTo(chosen)
                    }
                )
            }
        }
    }
}

@Composable
private fun pageLabel(frame: Frame, pageCount: Int): String {
    val pages = frame.spread.pages
    return if (pages.size == 1) {
        stringResource(R.string.page_progress, pages[0] + 1, pageCount)
    } else {
        stringResource(R.string.page_range_progress, pages.first() + 1, pages.last() + 1, pageCount)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheet(
    settings: BookSettings,
    screen: ScreenClass,
    onChange: (BookSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    // Fully expanded, as half a landscape screen would hide the last options.
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(onDismiss, sheetState = sheet) {
        SettingsContent(settings, screen, onChange)
    }
}

@Composable
private fun SettingsContent(
    settings: BookSettings, screen: ScreenClass, onChange: (BookSettings) -> Unit,
) {
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        Text(
            stringResource(R.string.book_settings),
            Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            stringResource(R.string.settings_hint),
            Modifier
                .padding(horizontal = 24.dp)
                .padding(bottom = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val current = settings.mode(screen)
        Column(Modifier.selectableGroup()) {
            for (mode in screen.modes) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(mode == current, role = Role.RadioButton) {
                            onChange(settings.withMode(screen, mode))
                        }
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(mode == current, onClick = null)
                    Text(stringResource(mode.label), Modifier.padding(start = 16.dp))
                }
            }
        }
        if (current == ViewMode.TWO_PAGES) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(!settings.stepByPairs, role = Role.Switch) {
                        onChange(settings.copy(stepByPairs = !it))
                    }
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .padding(end = 16.dp)
                ) {
                    Text(stringResource(R.string.step_single))
                    Text(
                        stringResource(R.string.step_single_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(!settings.stepByPairs, onCheckedChange = null)
            }
        }
    }
}

private val ViewMode.label
    get() = when (this) {
        ViewMode.PANELS -> R.string.mode_panels
        ViewMode.PAGE -> R.string.mode_page
        ViewMode.SCROLL -> R.string.mode_scroll
        ViewMode.TWO_PAGES -> R.string.mode_two_pages
    }

private const val PHONE = "spec:width=411dp,height=891dp"
private const val UNFOLDED = "spec:width=768dp,height=700dp"
private const val TABLET = "spec:width=1280dp,height=800dp,dpi=240"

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

@PreviewLightDark
@Composable
private fun TopBarPreview() = ComicReaderTheme { TopBar("Sample comic, volume 1", {}, {}) }

@PreviewLightDark
@Composable
private fun PageBarPreview() = ComicReaderTheme { PageBar(PreviewData.twoPageFrame(), 12) {} }

@Preview(name = "Settings, phone")
@Composable
private fun SettingsPhonePreview() = ComicReaderTheme {
    Surface { SettingsContent(BookSettings(), screen = ScreenClass.SMALL) {} }
}

@PreviewLightDark
@Composable
private fun SettingsMediumPreview() = ComicReaderTheme {
    Surface { SettingsContent(BookSettings(), ScreenClass.MEDIUM) {} }
}

@Preview(name = "Settings, 900dp and up")
@Composable
private fun SettingsLargePreview() = ComicReaderTheme {
    Surface { SettingsContent(BookSettings(), ScreenClass.LARGE) {} }
}

@Preview(name = "Settings sheet", device = PHONE)
@Composable
private fun SettingsSheetPreview() = ComicReaderTheme {
    SettingsSheet(BookSettings(), screen = ScreenClass.SMALL, onChange = {}, onDismiss = {})
}
