package eu.kutscheid.comicreader.download

import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import eu.kutscheid.comicreader.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.takeWhile
import org.koin.core.annotation.Single
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.time.Duration.Companion.milliseconds

/** The progress of the current download, for [DownloadJob] and [DownloadService]. */
@Single
class DownloadNotification(private val context: Context, private val downloads: Downloads) {
    /** Passes on the changes, and returns as soon as there is nothing left to download. */
    suspend fun follow(show: (Notification) -> Unit) =
        downloads.current.takeWhile { it != null }.collect {
            show(build(it))
            delay(UPDATE_INTERVAL)
        }

    /** Works without the permission for notifications, too; the user just does not see any then. */
    fun current(): Notification {
        NotificationManagerCompat.from(context).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(context.getString(R.string.downloads))
                .build(),
        )
        return build(downloads.current.value)
    }

    private fun build(download: Download?): Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_book)
            .setContentTitle(download?.title ?: context.getString(R.string.downloads))
            .setContentText(context.getString(R.string.downloading))
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .addAction(
                R.drawable.ic_close, context.getString(android.R.string.cancel),
                PendingIntent.getBroadcast(
                    context, 0, Intent(context, CancelDownloadReceiver::class.java),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        // Like a tap on the app's icon: returns to where the user left.
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            builder.setContentIntent(
                PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE),
            )
        }
        val total = download?.total
        if (total != null) {
            val percent = (download.bytes * 100 / total).toInt().coerceIn(0, 100)
            builder.setProgress(100, percent, false).setContentText(
                context.getString(
                    R.string.download_progress,
                    Formatter.formatShortFileSize(context, download.bytes),
                    Formatter.formatShortFileSize(context, total),
                ),
            )
        }
        return builder.build()
    }

    companion object {
        /** Of the notification. */
        const val ID = 1
        private const val CHANNEL = "downloads"
        private val UPDATE_INTERVAL = 500.milliseconds
    }
}

/** The button of [DownloadNotification]. */
class CancelDownloadReceiver : BroadcastReceiver(), KoinComponent {
    private val downloads: Downloads by inject()

    override fun onReceive(context: Context, intent: Intent) = downloads.cancel()
}
