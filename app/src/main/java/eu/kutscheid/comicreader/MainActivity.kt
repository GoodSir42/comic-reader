package eu.kutscheid.comicreader

import android.content.ContentResolver
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.LifecycleStartEffect
import eu.kutscheid.comicreader.download.Downloads
import eu.kutscheid.comicreader.download.ReadyNotification
import eu.kutscheid.comicreader.reader.ScreenClass
import eu.kutscheid.comicreader.ui.LibraryScreen
import eu.kutscheid.comicreader.ui.ReaderScreen
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Not again when the activity is recreated or reopened from the recent apps.
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromHistory) openDownloaded(intent)
        setContent {
            val screen = ScreenClass.of(LocalConfiguration.current.smallestScreenWidthDp)
            LaunchedEffect(screen) { viewModel.setScreen(screen) }
            val state by viewModel.state.collectAsState()
            ComicReaderTheme {
                val reader = state.reader
                LifecycleStartEffect(reader) {
                    // Opened by now, also if the user did not use the notification.
                    reader?.let { ReadyNotification.cancel(this@MainActivity, it.book.value.uri) }
                    onStopOrDispose {}
                }
                if (reader != null) {
                    ReaderScreen(reader, screen, onClose = viewModel::closeReader)
                } else {
                    LibraryScreen(state, viewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openDownloaded(intent)
    }

    override fun onStart() {
        super.onStart()
        Downloads.of(this).appVisible = true
    }

    override fun onStop() {
        super.onStop()
        Downloads.of(this).appVisible = false
    }

    /** Other apps can start this activity, too, so accept nothing but documents. */
    private fun openDownloaded(intent: Intent) {
        val uri = intent.data ?: return
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) viewModel.openDownloaded(uri)
    }
}
