package eu.kutscheid.comicreader.download

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import co.touchlab.kermit.Logger
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

private val log = Logger.withTag("DownloadService")

/** Does the same as [DownloadJob], up to Android 13. */
class DownloadService : Service() {
    private val scope = MainScope()
    private val notification: DownloadNotification by inject()
    private var updates: Job? = null
    private lateinit var wakeLock: PowerManager.WakeLock

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // Otherwise the download almost stops when the screen is off.
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ComicReader:download")
        wakeLock.acquire(MAX_DURATION_MS)
    }

    @SuppressLint("ForegroundServiceType") // Only required from Android 14 on.
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Required after every start, even if the download is over already.
        startForeground(DownloadNotification.ID, notification.current())
        updates?.cancel()
        updates = scope.launch {
            notification.follow { startForeground(DownloadNotification.ID, it) }
            // Does not stop the service if another download was started in the meantime.
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        if (wakeLock.isHeld) wakeLock.release()
    }

    companion object {
        private const val MAX_DURATION_MS = 6 * 60 * 60 * 1000L

        internal fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(
                    context, Intent(context, DownloadService::class.java),
                )
            } catch (e: IllegalStateException) {
                // Not allowed from the background. The download runs for as long as the app does.
                log.w(e) { "Cannot keep the app running" }
            }
        }
    }
}
