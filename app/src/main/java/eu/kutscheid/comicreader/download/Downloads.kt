package eu.kutscheid.comicreader.download

import android.content.Context
import android.net.Uri
import android.os.Build
import eu.kutscheid.comicreader.data.Documents
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single
import java.io.File

/** A book being copied to the device; [total] is null if the provider does not tell the size. */
data class Download(val uri: Uri, val title: String, val bytes: Long = 0, val total: Long? = null)

/**
 * Copies remote books to the device, one at a time. Downloads do not belong to a screen: they go on
 * while the app is in the background, for which [DownloadJob] or [DownloadService] keeps the
 * process running.
 */
@Single
class Downloads(
    private val context: Context,
    private val documents: Documents,
    private val readyNotification: ReadyNotification,
    @Named("IODispatcher")
    ioDispatcher: CoroutineDispatcher,
) {
    private class Running(val uri: Uri, val job: Job, val result: CompletableDeferred<File>)

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private var running: Running? = null

    private val _current = MutableStateFlow<Download?>(null)
    val current = _current.asStateFlow()

    /** While the app is visible, finished books just open. Otherwise a notification tells of them. */
    @Volatile
    var appVisible = false

    /**
     * Waits for the copy of [uri], joining a download that is already running. Any other download is
     * stopped. Cancelling the caller only ends the waiting; use [cancel] to stop the download.
     */
    suspend fun get(uri: Uri, title: String): File = start(uri, title).await()

    @Synchronized
    fun cancel() {
        running?.run {
            job.cancel()
            // The job itself may still be stuck reading.
            result.cancel()
        }
        running = null
        _current.value = null
    }

    @Synchronized
    private fun start(uri: Uri, title: String): CompletableDeferred<File> {
        running?.let { if (it.uri == uri) return it.result }
        cancel()
        _current.value = Download(uri, title)
        val result = CompletableDeferred<File>()
        val job = scope.launch {
            try {
                val file = documents.download(uri) { bytes, total ->
                    ensureActive()
                    _current.update {
                        if (it?.uri == uri) it.copy(bytes = bytes, total = total) else it
                    }
                }
                // Before finishing, as the process may be stopped from then on.
                if (!appVisible) readyNotification.show(uri, title)
                finish(result)
                result.complete(file)
            } catch (e: Exception) {
                finish(result)
                result.completeExceptionally(e)
            }
        }
        running = Running(uri, job, result)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) DownloadJob.start(context)
        else DownloadService.start(context)
        return result
    }

    @Synchronized
    private fun finish(result: CompletableDeferred<File>) {
        if (running?.result !== result) return
        running = null
        _current.value = null
    }
}
