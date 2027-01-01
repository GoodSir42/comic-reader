package eu.kutscheid.comicreader.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.navigation.NavEvent
import eu.kutscheid.comicreader.navigation.NavigationEffect
import eu.kutscheid.comicreader.navigation.OpeningRoute
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/** Shown on top of the previous screen until the book can be read. */
@Composable
fun OpeningScreen(
    route: OpeningRoute,
    onNavigate: (NavEvent) -> Unit,
    viewModel: OpeningViewModel = koinViewModel { parametersOf(route) },
) {
    val state by viewModel.state.collectAsState()
    NavigationEffect(viewModel.navigation, onNavigate)
    if (state.downloading) AskForNotifications()
    OpeningDialog(viewModel::cancel)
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

@Preview
@Composable
private fun OpeningDialogPreview() = ComicReaderTheme { OpeningDialog {} }
