package eu.kutscheid.comicreader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.UiState
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme

private val EDGE = 16.dp
private val GAP = 16.dp

/** Two columns on phones; on wider screens as many as fit without the covers getting too small. */
internal object CoverColumns : GridCells {
    private val phone = GridCells.Fixed(2)
    private val larger = GridCells.Adaptive(168.dp)

    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val cells = if (availableSize < 560.dp.roundToPx()) phone else larger
        return with(cells) { calculateCrossAxisCellSizes(availableSize, spacing) }
    }
}

/** The comic read last, the folders, and the covers of all other comics opened so far. */
@Composable
internal fun Home(state: UiState, actions: LibraryActions, padding: PaddingValues) {
    val direction = LocalLayoutDirection.current
    LazyVerticalGrid(
        columns = CoverColumns,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = padding.calculateStartPadding(direction) + EDGE,
            top = padding.calculateTopPadding() + 8.dp,
            end = padding.calculateEndPadding(direction) + EDGE,
            bottom = padding.calculateBottomPadding() + EDGE,
        ),
        horizontalArrangement = Arrangement.spacedBy(GAP),
        verticalArrangement = Arrangement.spacedBy(GAP),
    ) {
        val current = state.recent.firstOrNull()
        if (current != null) {
            wideItem("current") {
                ContinueCard(
                    current, actions.coverFile(current),
                    onOpen = { actions.openBook(current.uri) },
                    onRemove = { actions.removeBook(current) },
                )
            }
        } else if (state.folders.isEmpty()) {
            wideItem("empty") { Hint(stringResource(R.string.library_empty), PaddingValues()) }
        }
        wideItem("add") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(actions.openFile) { Text(stringResource(R.string.open_file)) }
                OutlinedButton(actions.addFolder) { Text(stringResource(R.string.add_folder)) }
            }
        }
        if (state.folders.isNotEmpty()) {
            wideItem("folders") { Heading(stringResource(R.string.folders)) }
            items(state.folders, key = { "folder ${it.treeUri}" }) { folder ->
                FolderTile(
                    folder.name,
                    onOpen = { actions.enterFolder(folder) },
                    onRemove = { actions.removeFolder(folder) },
                    Modifier.animateItem(),
                )
            }
        }
        val others = state.recent.drop(1)
        if (others.isNotEmpty()) {
            wideItem("recent") { Heading(stringResource(R.string.recent)) }
            items(others, key = { "book ${it.key}" }) { book ->
                BookTile(
                    book, actions.coverFile(book),
                    onOpen = { actions.openBook(book.uri) },
                    onRemove = { actions.removeBook(book) },
                    Modifier.animateItem(),
                )
            }
        }
    }
}

/** An item across all columns. */
private fun LazyGridScope.wideItem(key: String, content: @Composable LazyGridItemScope.() -> Unit) =
    item(key, span = { GridItemSpan(maxLineSpan) }, content = content)

@Composable
private fun Heading(text: String) = Header(text, PaddingValues(top = 8.dp))

@PreviewLightDark
@Composable
private fun HomePreview() = ComicReaderTheme {
    Surface {
        Home(PreviewData.library, LibraryActions(), PaddingValues())
    }
}

@Preview(showBackground = true, device = UNFOLDED)
@Composable
private fun HomeUnfoldedPreview() = ComicReaderTheme {
    Home(PreviewData.library, LibraryActions(), PaddingValues())
}

@Preview(showBackground = true, device = TABLET)
@Composable
private fun HomeTabletPreview() = ComicReaderTheme {
    Home(PreviewData.library, LibraryActions(), PaddingValues())
}
