package eu.kutscheid.comicreader.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.data.Book
import eu.kutscheid.comicreader.data.Folder
import eu.kutscheid.comicreader.navigation.NavEvent
import eu.kutscheid.comicreader.navigation.NavigationEffect
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme
import org.koin.androidx.compose.koinViewModel

/** Everything the library can ask for. The defaults do nothing, for previews. */
data class LibraryActions(
    val openFile: () -> Unit = {},
    val addFolder: () -> Unit = {},
    val openBook: (Uri) -> Unit = {},
    val removeBook: (Book) -> Unit = {},
    val openFolder: (Folder) -> Unit = {},
    val removeFolder: (Folder) -> Unit = {},
    val openSettings: () -> Unit = {},
)

/** Connects [LibraryContent] to the view model and the system file pickers. */
@Composable
fun LibraryScreen(
    onNavigate: (NavEvent) -> Unit, viewModel: LibraryViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    NavigationEffect(viewModel.navigation, onNavigate)
    // Also after returning from a book.
    LaunchedEffect(viewModel) { viewModel.refresh() }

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

    LibraryContent(
        state,
        LibraryActions(
            // Providers label CBZ files inconsistently, so any type can be picked here and the
            // content decides.
            openFile = { launchPicker { filePicker.launch(arrayOf("*/*")) } },
            addFolder = { launchPicker { folderPicker.launch(null) } },
            openBook = viewModel::openBook,
            removeBook = viewModel::removeBook,
            openFolder = viewModel::openFolder,
            removeFolder = viewModel::removeFolder,
            openSettings = viewModel::openSettings,
        ),
    )
}

@Composable
private fun LibraryContent(state: LibraryUiState, actions: LibraryActions) = AppScaffold(
    stringResource(R.string.app_name),
    actions = {
        IconAction(R.drawable.ic_settings, stringResource(R.string.settings), actions.openSettings)
    },
) { padding -> Home(state, actions, padding) }

@PreviewScreenSizes
@PreviewLightDark
@Composable
private fun LibraryPreview() = ComicReaderTheme {
    LibraryContent(PreviewData.library, LibraryActions())
}

@Preview
@Composable
private fun LibraryEmptyPreview() = ComicReaderTheme {
    LibraryContent(LibraryUiState(), LibraryActions())
}
