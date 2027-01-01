package eu.kutscheid.comicreader.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.UiState
import eu.kutscheid.comicreader.data.Book
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun Home(state: UiState, actions: LibraryActions, padding: PaddingValues) {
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

@Preview(showBackground = true)
@Composable
private fun HomePreview() = ComicReaderTheme {
    Home(PreviewData.library, LibraryActions(), PaddingValues())
}

@Preview(showBackground = true)
@Composable
private fun CoverPlaceholderPreview() = ComicReaderTheme { Cover(PreviewData.book, null) }
