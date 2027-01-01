package eu.kutscheid.comicreader.download

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.system.Os
import androidx.test.platform.app.InstrumentationRegistry
import eu.kutscheid.comicreader.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koin.core.context.GlobalContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds

/** Downloads from pipes, which deliver just as much as the test has written. */
@Suppress("BlockingMethodInNonBlockingContext")
class DownloadsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val downloads = GlobalContext.get().get<Downloads>()
    private val readyNotification = GlobalContext.get().get<ReadyNotification>()
    private val pipes = mutableListOf<File>()
    private val stored = mutableListOf<File>()

    private fun pipe(name: String): File = File(context.cacheDir, name).also {
        it.delete()
        Os.mkfifo(it.path, "600".toInt(8))
        pipes += it
    }

    private fun copies() = File(context.cacheDir, "books").list().orEmpty().toSet()

    private fun parts() = copies().filter { it.endsWith(".part") }

    private fun test(block: suspend CoroutineScope.() -> Unit) =
        runBlocking(Dispatchers.IO) { withTimeout(10_000.milliseconds, block) }

    private fun allowNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun cleanUp() {
        downloads.cancel()
        downloads.appVisible = false
        pipes.forEach { readyNotification.cancel(Uri.fromFile(it)) }
        (pipes + stored).forEach { it.delete() }
    }

    @Test
    fun goesOnWithoutAnyoneWaiting() = test {
        val pipe = pipe("slow.cbz")
        val uri = Uri.fromFile(pipe)
        val screen = launch { downloads.get(uri, "Slow") }
        FileOutputStream(pipe).use { provider ->
            provider.write(ByteArray(1000) { 1 })
            downloads.current.first { it?.bytes == 1000L }
            screen.cancelAndJoin()
            assertEquals("Slow", downloads.current.value?.title)

            // The next screen joins the same download.
            val next = async(start = CoroutineStart.UNDISPATCHED) { downloads.get(uri, "Slow") }
            provider.write(ByteArray(500) { 2 })
            provider.close()
            val file = next.await().also { stored += it }
            assertArrayEquals(ByteArray(1500) { if (it < 1000) 1 else 2 }, file.readBytes())
            assertNull(downloads.current.value)
        }
    }

    @Test
    fun cancelStopsWaitingAtOnce() = test {
        val before = copies()
        val pipe = pipe("stuck.cbz")
        val waiting = async { runCatching { downloads.get(Uri.fromFile(pipe), "Stuck") } }
        FileOutputStream(pipe).use {
            it.write(1)
            downloads.current.first { download -> download?.bytes == 1L }
            downloads.cancel()
            // Although the provider still has not delivered the rest.
            assertTrue(waiting.await().exceptionOrNull() is CancellationException)
            assertNull(downloads.current.value)
        }
        // Nothing is kept, although the stream has ended by now.
        while (parts().isNotEmpty()) delay(20.milliseconds)
        assertEquals(emptySet<String>(), copies() - before)
    }

    @Test
    fun anotherBookReplacesTheDownload() = test {
        val first = pipe("first.cbz")
        val second = pipe("second.cbz")
        val waiting = async { runCatching { downloads.get(Uri.fromFile(first), "First") } }
        FileOutputStream(first).use { slow ->
            slow.write(1)
            downloads.current.first { it?.bytes == 1L }
            val next = async(start = CoroutineStart.UNDISPATCHED) {
                downloads.get(Uri.fromFile(second), "Second")
            }
            assertTrue(waiting.await().exceptionOrNull() is CancellationException)
            assertEquals("Second", downloads.current.value?.title)
            FileOutputStream(second).use { it.write(7) }
            val file = next.await().also { stored += it }
            assertArrayEquals(byteArrayOf(7), file.readBytes())
        }
    }

    @Test
    fun notifiesOnlyWhileTheAppIsNotVisible() = test {
        allowNotifications()
        val manager = context.getSystemService(NotificationManager::class.java)
        for (visible in listOf(true, false)) {
            downloads.appVisible = visible
            val pipe = pipe("ready$visible.cbz")
            val uri = Uri.fromFile(pipe)
            val book = async { downloads.get(uri, "Ready") }
            FileOutputStream(pipe).use { it.write(1) }
            stored += book.await()
            delay(500.milliseconds)
            val shown = manager.activeNotifications.any { it.tag == uri.toString() }
            readyNotification.cancel(uri)
            assertEquals(!visible, shown)
        }
    }

    /** With a job or a service, depending on the version of Android. */
    @Test
    fun showsProgressThatCanBeCancelled() = test {
        allowNotifications()
        // Neither may be started while the app is in the background.
        val activity = InstrumentationRegistry.getInstrumentation().startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        val manager = context.getSystemService(NotificationManager::class.java)
        fun progress() = manager.activeNotifications.find { it.id == DownloadNotification.ID }
        val pipe = pipe("progress.cbz")
        val waiting = async { runCatching { downloads.get(Uri.fromFile(pipe), "Progress") } }
        FileOutputStream(pipe).use {
            it.write(1)
            while (progress() == null) delay(50.milliseconds)
            progress()!!.notification.actions.single().actionIntent.send()
            assertTrue(waiting.await().exceptionOrNull() is CancellationException)
            while (progress() != null) delay(50.milliseconds)
        }
        activity.finish()
    }

    @Test
    fun reportsErrors() = test {
        val missing = Uri.fromFile(File(context.cacheDir, "missing.cbz"))
        val error = runCatching { downloads.get(missing, "Missing") }.exceptionOrNull()
        assertTrue("$error", error is IOException)
        assertNull(downloads.current.value)
    }
}
