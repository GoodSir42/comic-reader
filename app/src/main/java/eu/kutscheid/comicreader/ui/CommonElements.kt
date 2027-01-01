package eu.kutscheid.comicreader.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme

@Composable
internal fun RemoveButton(name: String, onClick: () -> Unit) {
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

@Preview(showBackground = true)
@Composable
private fun RemoveButtonPreview() = ComicReaderTheme { RemoveButton("Book") {} }

@Preview(showBackground = true)
@Composable
private fun HeaderPreview() = ComicReaderTheme { Header(stringResource(R.string.recent)) }

@Preview(showBackground = true)
@Composable
private fun HintPreview() = ComicReaderTheme { Hint(stringResource(R.string.library_empty)) }
