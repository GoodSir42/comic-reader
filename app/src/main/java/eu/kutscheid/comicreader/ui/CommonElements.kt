package eu.kutscheid.comicreader.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme

/** A screen with a title, and a way back unless it is the first one. */
@Composable
internal fun AppScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) = Scaffold(
    topBar = {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { if (onBack != null) BackAction(onBack) },
            actions = actions,
            windowInsets = WindowInsets.safeDrawing
                .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        )
    },
    contentWindowInsets = WindowInsets.safeDrawing,
    content = content,
)

/** [label] is read out by screen readers. */
@Composable
internal fun IconAction(@DrawableRes icon: Int, label: String, onClick: () -> Unit) =
    IconButton(onClick) { Icon(painterResource(icon), label) }

@Composable
internal fun BackAction(onClick: () -> Unit) =
    IconAction(R.drawable.ic_back, stringResource(R.string.back), onClick)

/** In the middle of the available space. */
@Composable
internal fun Loading(modifier: Modifier = Modifier) =
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

@Composable
internal fun Header(
    text: String, padding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
) = Text(
    text,
    Modifier.padding(padding),
    color = MaterialTheme.colorScheme.primary,
    style = MaterialTheme.typography.titleSmall,
)

@Composable
internal fun Hint(text: String, padding: PaddingValues = PaddingValues(16.dp)) = Text(
    text,
    Modifier
        .fillMaxWidth()
        .padding(padding),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Preview(heightDp = 200)
@Composable
private fun AppScaffoldPreview() = ComicReaderTheme {
    AppScaffold(
        stringResource(R.string.settings), onBack = {},
        actions = { IconAction(R.drawable.ic_tune, stringResource(R.string.book_settings)) {} },
    ) { Loading(Modifier.padding(it)) }
}

@Preview(showBackground = true)
@Composable
private fun HeaderPreview() = ComicReaderTheme { Header(stringResource(R.string.recent)) }

@Preview(showBackground = true)
@Composable
private fun HintPreview() = ComicReaderTheme { Hint(stringResource(R.string.library_empty)) }
