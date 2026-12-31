package eu.kutscheid.comicreader.ui

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import eu.kutscheid.comicreader.AppViewModel
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.Storage
import eu.kutscheid.comicreader.StoredCopy
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme

/** App-wide settings: storage used by downloaded books, and the library licenses. */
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

private fun LazyListScope.storageItems(
    storage: Storage, onDelete: (StoredCopy) -> Unit, onClear: () -> Unit,
) {
    item {
        ListItem(
            supportingContent = {
                Text(stringResource(R.string.storage_free, fileSize(storage.freeBytes)))
            },
            content = {
                val used = fileSize(storage.copies.sumOf { it.bytes })
                Text(stringResource(R.string.storage_used, used))
            },
        )
    }
    if (storage.copies.isEmpty()) return
    items(storage.copies, key = { it.key }) { copy -> CopyRow(copy) { onDelete(copy) } }
    item {
        OutlinedButton(onClear, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.storage_clear))
        }
    }
}

@Composable
private fun CopyRow(copy: StoredCopy, onDelete: () -> Unit) {
    val title = copy.title ?: stringResource(R.string.storage_unknown)
    ListItem(
        leadingContent = { Icon(painterResource(R.drawable.ic_book), null) },
        trailingContent = {
            IconButton(onDelete) {
                Icon(
                    painterResource(R.drawable.ic_close),
                    stringResource(R.string.storage_delete, title),
                )
            }
        },
        supportingContent = { Text(fileSize(copy.bytes)) },
        content = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

@Composable
private fun ClearDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.storage_clear_question)) },
        text = { Text(stringResource(R.string.storage_clear_explanation)) },
        confirmButton = {
            TextButton(onConfirm) { Text(stringResource(R.string.delete)) }
        },
        dismissButton = {
            TextButton(onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
private fun fileSize(bytes: Long): String =
    Formatter.formatShortFileSize(LocalContext.current, bytes)

@PreviewLightDark
@Composable
private fun SettingsPreview() = ComicReaderTheme { SettingsContent(PreviewData.storage) }

@Preview
@Composable
private fun SettingsNoDownloadsPreview() = ComicReaderTheme {
    SettingsContent(PreviewData.storage.copy(copies = emptyList()))
}

@Preview
@Composable
private fun CopyRowPreview() = ComicReaderTheme { CopyRow(PreviewData.storage.copies[0]) {} }

@Preview
@Composable
private fun ClearDialogPreview() = ComicReaderTheme { ClearDialog({}, {}) }
