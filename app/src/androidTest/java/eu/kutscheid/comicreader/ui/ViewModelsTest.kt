package eu.kutscheid.comicreader.ui

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import eu.kutscheid.comicreader.MainViewModel
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.data.Book
import eu.kutscheid.comicreader.data.BookOpener
import eu.kutscheid.comicreader.data.Documents
import eu.kutscheid.comicreader.data.Library
import eu.kutscheid.comicreader.download.Downloads
import eu.kutscheid.comicreader.download.ReadyNotification
import eu.kutscheid.comicreader.navigation.FolderRoute
import eu.kutscheid.comicreader.navigation.LicensesRoute
import eu.kutscheid.comicreader.navigation.NavEvent
import eu.kutscheid.comicreader.navigation.OpeningRoute
import eu.kutscheid.comicreader.navigation.ReaderRoute
import eu.kutscheid.comicreader.reader.Position
import eu.kutscheid.comicreader.reader.ScreenClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The view models with real files, but away from the data of the installed app. */
@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelsTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(app.cacheDir, "view-models-test")
    private val context = object : ContextWrapper(app) {
        override fun getFilesDir() = File(root, "files").apply { mkdirs() }
        override fun getCacheDir() = File(root, "cache").apply { mkdirs() }
        override fun getSharedPreferences(name: String, mode: Int) =
            super.getSharedPreferences("test-$name", mode)
    }

    private val dispatcher = StandardTestDispatcher()
    private val documents = Documents(context)
    private val library = Library(context)
    private val notification = ReadyNotification(context)
    private val downloads = Downloads(context, documents, notification, dispatcher)
        .apply { appVisible = true }
    private val opener = BookOpener(documents, library, downloads)

    /** Its scheduler never runs, so downloads start but get nowhere. */
    private val stuckDownloads = Downloads(
        context, documents, notification, StandardTestDispatcher(TestCoroutineScheduler()),
    )
    private val store = ViewModelStore()

    private fun test(block: suspend TestScope.() -> Unit) = runTest(dispatcher, testBody = block)

    /** One for each view model, which cancels it in the end. Replaces the main dispatcher. */
    private fun scope() = CoroutineScope(SupervisorJob() + dispatcher)
    private fun <T : ViewModel> T.stored() = also { store.put(it.toString(), it) }

    /** A comic that has to be copied, as it does not come from Android's own storage. */
    private fun comic(name: String = "Comic.cbz", pages: Int = 3): Uri {
        val file = File(root, name)
        ZipOutputStream(file.outputStream()).use { zip ->
            repeat(pages) {
                zip.putNextEntry(ZipEntry("$it.png"))
                createBitmap(60, 90).compress(Bitmap.CompressFormat.PNG, 100, zip)
            }
        }
        return Uri.fromFile(file)
    }

    private fun opening(uri: Uri) =
        OpeningViewModel(OpeningRoute("$uri"), opener, downloads, dispatcher, scope()).stored()

    private fun stuckOpening(uri: Uri) = OpeningViewModel(
        OpeningRoute("$uri"), BookOpener(documents, library, stuckDownloads), stuckDownloads,
        dispatcher, scope(),
    ).stored()

    private fun reader(uri: Uri) = ReaderViewModel(
        ReaderRoute("$uri", 1), ScreenClass.SMALL, opener, library, notification, dispatcher,
        scope(),
    ).stored()

    @Before
    fun setUp() {
        root.mkdirs()
    }

    @After
    fun cleanUp() {
        store.clear()
        dispatcher.scheduler.advanceUntilIdle()
        stuckDownloads.cancel()
        for (name in listOf("books", "folders")) {
            // Waits for pending writes, which would bring the file back for the next test.
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit(commit = true) { clear() }
            app.deleteSharedPreferences("test-$name")
        }
        root.deleteRecursively()
    }

    @Test
    fun opensABookAndReadsIt() = test {
        val uri = comic()
        val opening = opening(uri)
        val route = (opening.navigation.first() as NavEvent.Replace).route as ReaderRoute
        assertEquals("$uri", route.uri)

        val reader = reader(uri)
        advanceUntilIdle()
        assertEquals("Comic", reader.state.value.title)
        assertEquals(3, reader.state.value.pageCount)
        assertNotNull(reader.state.value.frame)
        assertTrue(library.coverFile(documents.keyOf(uri)).exists())

        reader.goToPage(2)
        reader.toggleControls()
        reader.openSettings()
        advanceUntilIdle()
        assertEquals(2, reader.state.value.frame?.spread?.position?.page)
        assertTrue(reader.state.value.controlsVisible && reader.state.value.settingsOpen)
        assertEquals(Position(2), library.book(documents.keyOf(uri))?.position)

        reader.close()
        assertEquals(NavEvent.Close(), reader.navigation.first())
    }

    @Test
    fun readerAsksToOpenTheBookAgainAfterARestart() = test {
        val reader = reader(comic())
        assertTrue((reader.navigation.first() as NavEvent.Replace).route is OpeningRoute)
        assertNull(reader.state.value.frame)
    }

    @Test
    fun saysWhyABookCannotBeOpened() = test {
        val text = File(root, "text.cbz").apply { writeText("Not a comic") }
        val unsupported = opening(Uri.fromFile(text)).navigation.first()
        assertEquals(NavEvent.Close(R.string.error_unsupported), unsupported)
        val missing = opening(Uri.fromFile(File(root, "missing.cbz"))).navigation.first()
        assertEquals(NavEvent.Close(R.string.error_open), missing)
    }

    @Test
    fun cancellingClosesTheDialogOnce() = test {
        val opening = opening(comic())
        opening.cancel()
        advanceUntilIdle()
        assertEquals(NavEvent.Close(), opening.navigation.first())
        // Nothing else was sent: the next event is the one of the second call.
        opening.cancel()
        assertEquals(NavEvent.Close(), opening.navigation.first())
        assertNull(opener.take(comic()))
    }

    @Test
    fun cancellingTheDownloadClosesTheDialog() = test {
        val opening = stuckOpening(comic())
        opening.state.first { it.downloading }
        stuckDownloads.cancel() // As its notification does.
        assertEquals(NavEvent.Close(), opening.navigation.first())
    }

    @Test
    fun libraryListsAndRemovesBooks() = test {
        val books = (1..3).map {
            val uri = Uri.parse("content://test/$it")
            Book("$it", uri, "Comic $it", pageCount = 10, lastOpened = it.toLong())
        }
        books.forEach(library::save)
        val model = LibraryViewModel(library, documents, dispatcher, scope()).stored()
        model.refresh()
        advanceUntilIdle()
        assertEquals(books.reversed(), model.state.value.recent.map { it.book })
        model.removeBook(books[1])
        advanceUntilIdle()
        assertEquals(listOf(books[2], books[0]), model.state.value.recent.map { it.book })
        model.openBook(books[0].uri)
        assertEquals(NavEvent.OpenBook("content://test/1"), model.navigation.first())
    }

    @Test
    fun anUnavailableFolderStaysListedButCloses() = test {
        val tree = Uri.parse("content://missing/tree/Comics")
        library.addFolder(tree)
        val model = LibraryViewModel(library, documents, dispatcher, scope()).stored()
        model.refresh()
        advanceUntilIdle()
        assertEquals(listOf("Comics"), model.state.value.folders.map { it.name })
        val route = FolderRoute("$tree", "Comics", "Comics")
        val folder = FolderViewModel(route, documents, dispatcher, scope()).stored()
        assertEquals(NavEvent.Close(R.string.error_folder), folder.navigation.first())
    }

    @Test
    fun settingsClearTheStorage() = test {
        opening(comic()).navigation.first()
        val model = SettingsViewModel(documents, library, dispatcher, scope()).stored()
        advanceUntilIdle()
        assertEquals(1, model.state.value.storage?.copies?.size)
        model.askToClear()
        assertTrue(model.state.value.confirmingClear)
        model.clear()
        advanceUntilIdle()
        assertFalse(model.state.value.confirmingClear)
        assertEquals(0, model.state.value.storage?.copies?.size)
        model.openLicenses()
        assertEquals(NavEvent.To(LicensesRoute), model.navigation.first())
    }

    @Test
    fun returnsToARunningDownload() = test {
        val uri = comic()
        stuckOpening(uri).state.first { it.downloading }
        val model = MainViewModel(stuckDownloads, scope()).stored()
        assertEquals(NavEvent.OpenBook("$uri"), model.navigation.first())
    }
}
