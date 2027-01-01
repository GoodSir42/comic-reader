package eu.kutscheid.comicreader.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.data.BookSettings
import eu.kutscheid.comicreader.reader.ScreenClass
import eu.kutscheid.comicreader.reader.ViewMode
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSheet(
    settings: BookSettings,
    screen: ScreenClass,
    onChange: (BookSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    // Fully expanded, as half a landscape screen would hide the last options.
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(onDismiss, sheetState = sheet) {
        SettingsContent(settings, screen, onChange)
    }
}

@Composable
private fun SettingsContent(
    settings: BookSettings, screen: ScreenClass, onChange: (BookSettings) -> Unit,
) {
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        Text(
            stringResource(R.string.book_settings),
            Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            stringResource(R.string.settings_hint),
            Modifier
                .padding(horizontal = 24.dp)
                .padding(bottom = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val current = settings.mode(screen)
        Column(Modifier.selectableGroup()) {
            for (mode in screen.modes) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(mode == current, role = Role.RadioButton) {
                            onChange(settings.withMode(screen, mode))
                        }
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(mode == current, onClick = null)
                    Text(stringResource(mode.label), Modifier.padding(start = 16.dp))
                }
            }
        }
        if (current == ViewMode.TWO_PAGES) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(!settings.stepByPairs, role = Role.Switch) {
                        onChange(settings.copy(stepByPairs = !it))
                    }
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .padding(end = 16.dp)
                ) {
                    Text(stringResource(R.string.step_single))
                    Text(
                        stringResource(R.string.step_single_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(!settings.stepByPairs, onCheckedChange = null)
            }
        }
    }
}

private val ViewMode.label
    get() = when (this) {
        ViewMode.PANELS -> R.string.mode_panels
        ViewMode.PAGE -> R.string.mode_page
        ViewMode.SCROLL -> R.string.mode_scroll
        ViewMode.TWO_PAGES -> R.string.mode_two_pages
    }

@Preview(name = "Settings, phone")
@Composable
private fun SettingsPhonePreview() = ComicReaderTheme {
    Surface { SettingsContent(BookSettings(), screen = ScreenClass.SMALL) {} }
}

@PreviewLightDark
@Composable
private fun SettingsMediumPreview() = ComicReaderTheme {
    Surface { SettingsContent(BookSettings(), ScreenClass.MEDIUM) {} }
}

@Preview(name = "Settings, 900dp and up")
@Composable
private fun SettingsLargePreview() = ComicReaderTheme {
    Surface { SettingsContent(BookSettings(), ScreenClass.LARGE) {} }
}

@Preview(name = "Settings sheet", device = PHONE)
@Composable
private fun SettingsSheetPreview() = ComicReaderTheme {
    SettingsSheet(BookSettings(), screen = ScreenClass.SMALL, onChange = {}, onDismiss = {})
}
