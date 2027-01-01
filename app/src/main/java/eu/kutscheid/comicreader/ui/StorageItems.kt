package eu.kutscheid.comicreader.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.Storage
import eu.kutscheid.comicreader.StoredCopy
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme

internal fun LazyListScope.storageItems(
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
internal fun ClearDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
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

@Preview
@Composable
private fun CopyRowPreview() = ComicReaderTheme { CopyRow(PreviewData.storage.copies[0]) {} }

@Preview
@Composable
private fun ClearDialogPreview() = ComicReaderTheme { ClearDialog({}, {}) }
