package eu.kutscheid.comicreader.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.data.Book
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Shape of a typical comic page. */
private const val PAGE_RATIO = 2f / 3f

/** From this width on, the card of the current comic shows its cover beside the text. */
private val WIDE_CARD = 480.dp

/** The comic to go on with. */
@Composable
internal fun ContinueCard(book: Book, cover: File?, onOpen: () -> Unit, onRemove: () -> Unit) {
    Removable(onOpen, onRemove, MaterialTheme.shapes.extraLarge) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            BoxWithConstraints {
                if (maxWidth >= WIDE_CARD) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Cover(
                            book, cover, Modifier
                                .width(176.dp)
                                .aspectRatio(PAGE_RATIO)
                        )
                        ContinueText(
                            book, Modifier
                                .weight(1f)
                                .padding(32.dp)
                        )
                    }
                } else {
                    Column {
                        // The upper part of the cover, which usually has the title.
                        Cover(
                            book, cover, Modifier
                                .fillMaxWidth()
                                .aspectRatio(4f / 3f)
                        )
                        ContinueText(book, Modifier.padding(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueText(book: Book, modifier: Modifier) =
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.continue_reading),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
        )
        Text(
            book.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.headlineSmall,
        )
        if (book.pageCount > 0) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReadingProgress(book, Modifier.weight(1f))
                PageNumber(book)
            }
        }
    }

/** A comic's cover with its title and how far it has been read. */
@Composable
internal fun BookTile(
    book: Book,
    cover: File?,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) = Removable(onOpen, onRemove, MaterialTheme.shapes.medium, modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Cover(
            book, cover, Modifier
                .fillMaxWidth()
                .aspectRatio(PAGE_RATIO)
                .clip(MaterialTheme.shapes.medium)
        )
        if (book.pageCount > 0) ReadingProgress(
            book, Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
        )
        Text(
            book.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall,
        )
        if (book.pageCount > 0) PageNumber(book)
    }
}

@Composable
internal fun FolderTile(
    name: String, onOpen: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier,
) = Removable(onOpen, onRemove, MaterialTheme.shapes.medium, modifier) {
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_folder), null)
            Text(
                name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}

/** Opens with a tap; a long press offers to remove it from the list. */
@Composable
private fun Removable(
    onOpen: () -> Unit, onRemove: () -> Unit, shape: Shape, modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    Box(modifier) {
        Box(
            Modifier
                .clip(shape)
                .combinedClickable(
                    onLongClickLabel = stringResource(R.string.more_options),
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    },
                    onClick = onOpen,
                ),
        ) { content() }
        DropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.remove)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_close), null) },
                onClick = {
                    menuOpen = false
                    onRemove()
                },
            )
        }
    }
}

/** [Book.pageCount] must be known. The page number beside it says the same to screen readers. */
@Composable
private fun ReadingProgress(book: Book, modifier: Modifier) = LinearProgressIndicator(
    progress = { (book.position.page + 1f) / book.pageCount },
    modifier = modifier.clearAndSetSemantics {},
    drawStopIndicator = {},
)

@Composable
private fun PageNumber(book: Book) = Text(
    stringResource(R.string.page_progress, book.position.page + 1, book.pageCount),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodySmall,
)

/** Fills its place with the cover, or with an icon if there is none. */
@Composable
private fun Cover(book: Book, file: File?, modifier: Modifier) {
    var loaded by remember(book.key) { mutableStateOf(false) }
    val cover by produceState<ImageBitmap?>(null, book.key, book.lastOpened) {
        value = withContext(Dispatchers.IO) {
            file?.let { BitmapFactory.decodeFile(it.path) }?.asImageBitmap()
        }
        loaded = true
    }
    Box(
        modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val image = cover
        if (image != null) {
            // A wide cover has the back on its left half.
            val isWide = image.width > image.height
            Image(
                image, null, Modifier.fillMaxSize(),
                alignment = if (isWide) Alignment.TopEnd else Alignment.TopCenter,
                contentScale = ContentScale.Crop,
            )
        } else if (loaded) {
            Icon(
                painterResource(R.drawable.ic_book), null, Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun ContinueCardPreview() =
    ComicReaderTheme { ContinueCard(PreviewData.book, null, {}, {}) }

@Preview(widthDp = 700)
@Composable
private fun ContinueCardWidePreview() =
    ComicReaderTheme { ContinueCard(PreviewData.book, null, {}, {}) }

@Preview(showBackground = true, widthDp = 180)
@Composable
private fun BookTilePreview() = ComicReaderTheme { BookTile(PreviewData.book, null, {}, {}) }

@Preview(widthDp = 180)
@Composable
private fun FolderTilePreview() = ComicReaderTheme { FolderTile("Comics", {}, {}) }
