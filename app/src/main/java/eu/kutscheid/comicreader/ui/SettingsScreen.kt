package eu.kutscheid.comicreader.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import eu.kutscheid.comicreader.AppViewModel
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.Storage
import eu.kutscheid.comicreader.StoredCopy
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme

/** App-wide settings: storage used by downloaded books, feedback, and the library licenses. */
@Composable
fun SettingsScreen(storage: Storage?, viewModel: AppViewModel, onBack: () -> Unit) {
    var librariesOpen by rememberSaveable { mutableStateOf(false) }
    if (librariesOpen) {
        InfoScreen(onBack = { librariesOpen = false })
        return
    }
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { viewModel.loadStorage() }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    SettingsContent(
        storage = storage,
        onDelete = viewModel::deleteCopy,
        onClear = { confirmClear = true },
        onOpenLibraries = { librariesOpen = true },
        onBack = onBack,
    )
    if (confirmClear) {
        ClearDialog(
            onConfirm = {
                confirmClear = false
                viewModel.deleteAllCopies()
            },
            onDismiss = { confirmClear = false },
        )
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
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onBack) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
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
