package eu.kutscheid.comicreader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.navigation.NavEvent
import eu.kutscheid.comicreader.navigation.NavigationEffect
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme
import org.koin.androidx.compose.koinViewModel

/** App-wide settings: storage used by downloaded books, feedback, and the library licenses. */
@Composable
fun SettingsScreen(
    onNavigate: (NavEvent) -> Unit, viewModel: SettingsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    NavigationEffect(viewModel.navigation, onNavigate)
    SettingsContent(
        storage = state.storage,
        onDelete = viewModel::delete,
        onClear = viewModel::askToClear,
        onOpenLibraries = viewModel::openLicenses,
        onBack = viewModel::close,
    )
    if (state.confirmingClear) {
        ClearDialog(onConfirm = viewModel::clear, onDismiss = viewModel::dismissClear)
    }
}

@Composable
private fun SettingsContent(
    storage: Storage?,
    onDelete: (StoredCopy) -> Unit = {},
    onClear: () -> Unit = {},
    onOpenLibraries: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    AppScaffold(stringResource(R.string.settings), onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item { Header(stringResource(R.string.storage)) }
            if (storage != null) storageItems(storage, onDelete, onClear)
            item { Hint(stringResource(R.string.storage_hint)) }
            feedbackItems()
            item { Header(stringResource(R.string.about)) }
            item {
                ListItem(
                    modifier = Modifier.clickable(onClick = onOpenLibraries),
                    content = { Text(stringResource(R.string.open_source_libraries)) },
                )
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun SettingsPreview() = ComicReaderTheme { SettingsContent(PreviewData.storage) }

@Preview
@Composable
private fun SettingsNoDownloadsPreview() = ComicReaderTheme {
    SettingsContent(PreviewData.storage.copy(copies = emptyList()))
}
