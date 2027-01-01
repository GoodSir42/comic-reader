package eu.kutscheid.comicreader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import eu.kutscheid.comicreader.FolderListing
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.data.FolderEntry
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme

@Composable
internal fun FolderContent(
    listing: FolderListing, actions: LibraryActions, padding: PaddingValues,
) {
    val entries = listing.entries
    if (entries == null) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding), contentAlignment = Alignment.Center
        ) {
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
