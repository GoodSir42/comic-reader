package eu.kutscheid.comicreader.ui

import android.content.ActivityNotFoundException
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.unit.dp
import eu.kutscheid.comicreader.AppViewModel
import eu.kutscheid.comicreader.FolderListing
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.UiState
import eu.kutscheid.comicreader.data.Book
import eu.kutscheid.comicreader.data.Folder
import eu.kutscheid.comicreader.data.FolderEntry
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Everything the library can ask for. The defaults do nothing, for previews. */
data class LibraryActions(
    val openFile: () -> Unit = {},
    val addFolder: () -> Unit = {},
    val openBook: (Uri) -> Unit = {},
    val removeBook: (Book) -> Unit = {},
    val enterFolder: (Folder) -> Unit = {},
    val leaveFolder: () -> Unit = {},
    val removeFolder: (Folder) -> Unit = {},
    val cancelOpening: () -> Unit = {},
    val errorShown: () -> Unit = {},
    val openSettings: () -> Unit = {},
    val coverFile: (Book) -> File? = { null },
)

/** Connects [LibraryContent] to the view model and the system file pickers. */
@Composable
fun LibraryScreen(state: UiState, viewModel: AppViewModel) {
    val filePicker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) viewModel.openPicked(uri)
    }
    val folderPicker = rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.addFolder(uri)
    }

    fun launchPicker(launch: () -> Unit) = try {
        launch()
    } catch (_: ActivityNotFoundException) {
        // Stripped-down devices without a system file picker.
    }

    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    if (settingsOpen) {
        SettingsScreen(state.storage, viewModel, onBack = { settingsOpen = false })
        return
    }
    BackHandler(enabled = state.folderPath.isNotEmpty(), onBack = viewModel::leaveFolder)
    LibraryContent(
        state,
        LibraryActions(
            // Providers label CBZ files inconsistently, so any type can be picked here and the
            // content decides.
            openFile = { launchPicker { filePicker.launch(arrayOf("*/*")) } },
            addFolder = { launchPicker { folderPicker.launch(null) } },
            openBook = viewModel::open,
            removeBook = viewModel::removeBook,
            enterFolder = viewModel::enterFolder,
            leaveFolder = viewModel::leaveFolder,
            removeFolder = viewModel::removeFolder,
            cancelOpening = viewModel::cancelOpening,
            errorShown = viewModel::errorShown,
            openSettings = { settingsOpen = true },
            coverFile = viewModel::coverFile,
        ),
    )
}

@Composable
private fun LibraryContent(state: UiState, actions: LibraryActions) {
    val snackbar = remember { SnackbarHostState() }
    val error = state.error?.let { stringResource(it) }
    LaunchedEffect(error) {
        if (error != null) {
            snackbar.showSnackbar(error)
            actions.errorShown()
        }
    }
    val listing = state.folderPath.lastOrNull()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        listing?.folder?.name ?: stringResource(R.string.app_name),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (listing != null) {
                        IconButton(onClick = actions.leaveFolder) {
                            Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    if (listing == null) {
                        IconButton(onClick = actions.openSettings) {
                            Icon(
                                painterResource(R.drawable.ic_settings),
                                stringResource(R.string.settings),
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (listing != null) FolderContent(listing, actions, padding)
        else Home(state, actions, padding)
    }

    if (state.opening) OpeningDialog(actions.cancelOpening)
}

@Composable
private fun OpeningDialog(onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        confirmButton = {
            TextButton(onClick = onCancel) { Text(stringResource(android.R.string.cancel)) }
        },
        text = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator()
                Text(stringResource(R.string.opening))
            }
        },
    )
}

@Composable
private fun Home(state: UiState, actions: LibraryActions, padding: PaddingValues) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
        item {
            Row(
                Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(actions.openFile) { Text(stringResource(R.string.open_file)) }
                OutlinedButton(actions.addFolder) { Text(stringResource(R.string.add_folder)) }
            }
        }
        if (state.recent.isEmpty() && state.folders.isEmpty()) {
            item { Hint(stringResource(R.string.library_empty)) }
        }
        if (state.folders.isNotEmpty()) {
            item { Header(stringResource(R.string.folders)) }
            items(state.folders, key = { it.treeUri.toString() }) { folder ->
                ListItem(
                    modifier = Modifier.clickable { actions.enterFolder(folder) },
                    leadingContent = { Icon(painterResource(R.drawable.ic_folder), null) },
                    trailingContent = {
                        RemoveButton(folder.name) { actions.removeFolder(folder) }
                    },
                    content = { Text(folder.name) },
                )
            }
        }
        if (state.recent.isNotEmpty()) {
            item { Header(stringResource(R.string.recent)) }
            items(state.recent, key = { it.key }) { book ->
                ListItem(
                    modifier = Modifier.clickable { actions.openBook(book.uri) },
                    leadingContent = { Cover(book, actions.coverFile(book)) },
                    trailingContent = { RemoveButton(book.title) { actions.removeBook(book) } },
                    supportingContent = {
                        Text(
                            stringResource(
                                R.string.page_progress, book.position.page + 1, book.pageCount,
                            ),
                        )
                    },
                    content = {
                        Text(book.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    },
                )
            }
        }
    }
}

@Composable
private fun FolderContent(
    listing: FolderListing, actions: LibraryActions, padding: PaddingValues,
) {
    val entries = listing.entries
    if (entries == null) {
        Box(Modifier
            .fillMaxSize()
            .padding(padding), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
        if (entries.isEmpty()) item { Hint(stringResource(R.string.folder_empty)) }
        items(entries) { entry ->
            ListItem(
                modifier = Modifier.clickable {
                    when (entry) {
                        is FolderEntry.SubFolder -> actions.enterFolder(entry.folder)
                        is FolderEntry.Comic -> actions.openBook(entry.uri)
                    }
                },
                leadingContent = {
                    val icon = when (entry) {
                        is FolderEntry.SubFolder -> R.drawable.ic_folder
                        is FolderEntry.Comic -> R.drawable.ic_book
                    }
                    Icon(painterResource(icon), null)
                },
                content = { Text(entry.name) },
            )
        }
    }
}

@Composable
private fun Cover(book: Book, file: File?) {
    val cover by produceState<ImageBitmap?>(null, book.key, book.lastOpened) {
        value = withContext(Dispatchers.IO) {
            file?.let { BitmapFactory.decodeFile(it.path) }?.asImageBitmap()
        }
    }
    Box(Modifier.size(48.dp, 72.dp), contentAlignment = Alignment.Center) {
        val image = cover
        if (image != null) {
            Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else {
            Icon(painterResource(R.drawable.ic_book), null)
        }
    }
}

@Composable
private fun RemoveButton(name: String, onClick: () -> Unit) {
    IconButton(onClick) {
        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.remove, name))
    }
}

@Composable
internal fun Header(text: String) = Text(
    text,
    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    color = MaterialTheme.colorScheme.primary,
    style = MaterialTheme.typography.titleSmall,
)

@Composable
internal fun Hint(text: String) = Text(
    text,
    Modifier
        .fillMaxWidth()
        .padding(16.dp),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@PreviewScreenSizes
@PreviewLightDark
@Composable
private fun LibraryPreview() = ComicReaderTheme {
    LibraryContent(PreviewData.library, LibraryActions())
}

@Preview
@Composable
private fun LibraryEmptyPreview() = ComicReaderTheme {
    LibraryContent(UiState(), LibraryActions())
}

@Preview
@Composable
private fun LibraryFolderPreview() = ComicReaderTheme {
    LibraryContent(UiState(folderPath = listOf(PreviewData.listing)), LibraryActions())
}

@Preview(showBackground = true)
@Composable
private fun HomePreview() = ComicReaderTheme {
    Home(PreviewData.library, LibraryActions(), PaddingValues())
}

@Preview(showBackground = true)
@Composable
private fun FolderContentPreview() = ComicReaderTheme {
    FolderContent(PreviewData.listing, LibraryActions(), PaddingValues())
}

@Preview(showBackground = true, heightDp = 200)
@Composable
private fun FolderContentLoadingPreview() = ComicReaderTheme {
    FolderContent(PreviewData.listing.copy(entries = null), LibraryActions(), PaddingValues())
}

@Preview(showBackground = true, heightDp = 100)
@Composable
private fun FolderContentEmptyPreview() = ComicReaderTheme {
    FolderContent(
        PreviewData.listing.copy(entries = emptyList()),
        LibraryActions(),
        PaddingValues()
    )
}

@Preview
@Composable
private fun OpeningDialogPreview() = ComicReaderTheme { OpeningDialog {} }

@Preview(showBackground = true)
@Composable
private fun CoverPlaceholderPreview() = ComicReaderTheme { Cover(PreviewData.book, null) }

@Preview(showBackground = true)
@Composable
private fun RemoveButtonPreview() = ComicReaderTheme { RemoveButton("Book") {} }

@Preview(showBackground = true)
@Composable
private fun HeaderPreview() = ComicReaderTheme { Header(stringResource(R.string.recent)) }

@Preview(showBackground = true)
@Composable
private fun HintPreview() = ComicReaderTheme { Hint(stringResource(R.string.library_empty)) }
