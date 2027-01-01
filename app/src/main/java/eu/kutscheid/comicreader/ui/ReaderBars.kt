package eu.kutscheid.comicreader.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.reader.Frame
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme
import kotlin.math.roundToInt

@Composable
internal fun TopBar(title: String, onClose: () -> Unit, onSettings: () -> Unit) {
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
internal fun pageLabel(frame: Frame, pageCount: Int): String {
    val pages = frame.spread.pages
    return if (pages.size == 1) {
        stringResource(R.string.page_progress, pages[0] + 1, pageCount)
    } else {
        stringResource(R.string.page_range_progress, pages.first() + 1, pages.last() + 1, pageCount)
    }
}

@PreviewLightDark
@Composable
private fun TopBarPreview() = ComicReaderTheme { TopBar("Sample comic, volume 1", {}, {}) }

@PreviewLightDark
@Composable
private fun PageBarPreview() = ComicReaderTheme { PageBar(PreviewData.twoPageFrame(), 12) {} }
