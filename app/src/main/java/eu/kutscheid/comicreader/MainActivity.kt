package eu.kutscheid.comicreader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import eu.kutscheid.comicreader.reader.ScreenClass
import eu.kutscheid.comicreader.ui.LibraryScreen
import eu.kutscheid.comicreader.ui.ReaderScreen
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val screen = ScreenClass.of(LocalConfiguration.current.smallestScreenWidthDp)
            LaunchedEffect(screen) { viewModel.setScreen(screen) }
            val state by viewModel.state.collectAsState()
            ComicReaderTheme {
                val reader = state.reader
                if (reader != null) {
                    ReaderScreen(reader, screen, onClose = viewModel::closeReader)
                } else {
                    LibraryScreen(state, viewModel)
                }
            }
        }
    }
}
