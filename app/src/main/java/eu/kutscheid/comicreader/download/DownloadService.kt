package eu.kutscheid.comicreader.download

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.text.format.Formatter
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import eu.kutscheid.comicreader.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/** Keeps the app running and shows a notification for as long as [Downloads] has work to do. */
class DownloadService : Service() {
    private val scope = MainScope()
    private val downloads by lazy { Downloads.of(this) }
    private var updates: Job? = null
    private lateinit var wakeLock: PowerManager.WakeLock

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.downloads))
                .build(),
        )
        // Otherwise the download almost stops when the screen is off.
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ComicReader:download")
        wakeLock.acquire(MAX_DURATION_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) downloads.cancel()
        // Required after every start, even if the download is over already.
        show(downloads.current.value)
        updates?.cancel()
        updates = scope.launch {
            downloads.current.takeWhile { it != null }.collect {
                show(it)
                delay(UPDATE_INTERVAL)
            }
            // Does not stop the service if another download was started in the meantime.
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    /** The system's time limit, six hours in the background. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Download takes too long")
        downloads.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        if (wakeLock.isHeld) wakeLock.release()
    }

    /** Works without the permission for notifications, too; the user just does not see any then. */
    @SuppressLint("InlinedApi") // Ignored by ServiceCompat before Android 10.
    private fun show(download: Download?) = ServiceCompat.startForeground(
        this, NOTIFICATION, notification(download), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
    )

    private fun notification(download: Download?): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_book)
            .setContentTitle(download?.title ?: getString(R.string.downloads))
            .setContentText(getString(R.string.downloading))
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .addAction(
                R.drawable.ic_close, getString(android.R.string.cancel),
                PendingIntent.getService(
                    this, 0,
                    Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        // Like a tap on the app's icon: returns to where the user left.
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            builder.setContentIntent(
                PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE),
            )
        }
        val total = download?.total
        if (total != null) {
            val percent = (download.bytes * 100 / total).toInt().coerceIn(0, 100)
            builder.setProgress(100, percent, false).setContentText(
                getString(
                    R.string.download_progress,
                    Formatter.formatShortFileSize(this, download.bytes),
                    Formatter.formatShortFileSize(this, total),
                ),
            )
        }
        return builder.build()
    }

    companion object {
        private const val TAG = "DownloadService"
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION = 1
        private const val ACTION_CANCEL = "cancel"
        private val UPDATE_INTERVAL = 500.milliseconds
        private const val MAX_DURATION_MS = 6 * 60 * 60 * 1000L

        internal fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(
                    context, Intent(context, DownloadService::class.java),
                )
            } catch (e: IllegalStateException) {
                // Not allowed from the background. The download runs for as long as the app does.
                Log.w(TAG, "Cannot keep the app running", e)
            }
        }
    }
}
