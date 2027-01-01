package eu.kutscheid.comicreader.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.unit.dp
import eu.kutscheid.comicreader.AppViewModel
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.UiState
import eu.kutscheid.comicreader.data.Book
import eu.kutscheid.comicreader.data.Folder
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme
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

    val downloading by viewModel.downloading.collectAsState(false)
    if (downloading) AskForNotifications()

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

/** The progress of downloads is shown in a notification, too. Does not insist if the user said no. */
@Composable
private fun AskForNotifications() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val activity = LocalActivity.current ?: return
    val launcher = rememberLauncherForActivityResult(RequestPermission()) {}
    LaunchedEffect(Unit) {
        val permission = Manifest.permission.POST_NOTIFICATIONS
        val granted = activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        val declined = activity.shouldShowRequestPermissionRationale(permission)
        if (!granted && !declined) launcher.launch(permission)
    }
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
                windowInsets = WindowInsets.safeDrawing
                    .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets.safeDrawing,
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

@Preview
@Composable
private fun OpeningDialogPreview() = ComicReaderTheme { OpeningDialog {} }
