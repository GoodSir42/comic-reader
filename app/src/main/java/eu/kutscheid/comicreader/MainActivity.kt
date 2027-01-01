package eu.kutscheid.comicreader

import android.content.ContentResolver
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import eu.kutscheid.comicreader.download.Downloads
import eu.kutscheid.comicreader.navigation.AppNavigation
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModel()
    private val downloads: Downloads by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Not again when the activity is recreated or reopened from the recent apps.
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromHistory) openBook(intent)
        setContent {
            ComicReaderTheme { AppNavigation(viewModel) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openBook(intent)
    }

    override fun onStart() {
        super.onStart()
        downloads.appVisible = true
    }

    override fun onStop() {
        super.onStop()
        downloads.appVisible = false
    }

    /** Other apps can start this activity, too, so accept nothing but documents. */
    private fun openBook(intent: Intent) {
        val uri = intent.data ?: return
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) viewModel.openBook(uri.toString())
    }
}
