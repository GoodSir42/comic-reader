package eu.kutscheid.comicreader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.data.FolderEntry
import eu.kutscheid.comicreader.navigation.FolderRoute
import eu.kutscheid.comicreader.navigation.NavEvent
import eu.kutscheid.comicreader.navigation.NavigationEffect
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun FolderScreen(
    route: FolderRoute,
    onNavigate: (NavEvent) -> Unit,
    viewModel: FolderViewModel = koinViewModel { parametersOf(route) },
) {
    val state by viewModel.state.collectAsState()
    NavigationEffect(viewModel.navigation, onNavigate)
    FolderContent(state, viewModel::open, viewModel::close)
}

@Composable
private fun FolderContent(
    state: FolderUiState, onOpen: (FolderEntry) -> Unit = {}, onBack: () -> Unit = {},
) = AppScaffold(state.name, onBack) { padding ->
    if (state.entries == null) Loading(Modifier.padding(padding))
    else Entries(state.entries, onOpen, padding)
}

@Composable
private fun Entries(
    entries: List<FolderEntry>, onOpen: (FolderEntry) -> Unit, padding: PaddingValues,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
        if (entries.isEmpty()) item { Hint(stringResource(R.string.folder_empty)) }
        items(entries) { entry ->
            ListItem(
                modifier = Modifier.clickable { onOpen(entry) },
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

@Preview
@Composable
private fun FolderPreview() = ComicReaderTheme { FolderContent(PreviewData.folderState) }

@Preview(heightDp = 200)
@Composable
private fun FolderLoadingPreview() =
    ComicReaderTheme { FolderContent(PreviewData.folderState.copy(entries = null)) }

@Preview(heightDp = 200)
@Composable
private fun FolderEmptyPreview() =
    ComicReaderTheme { FolderContent(PreviewData.folderState.copy(entries = emptyList())) }
