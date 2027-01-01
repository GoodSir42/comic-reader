package eu.kutscheid.comicreader.download

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import eu.kutscheid.comicreader.MainActivity
import eu.kutscheid.comicreader.R
import org.koin.core.annotation.Single

/** Tells the user that a book was downloaded; a tap opens it. One per book. */
@Single
class ReadyNotification(private val context: Context) {
    @SuppressLint("MissingPermission") // Without the permission, the system ignores it.
    fun show(uri: Uri, title: String) {
        val manager = NotificationManagerCompat.from(context)
        // Not silent, unlike the progress of a download.
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(context.getString(R.string.finished_downloads))
                .build(),
        )
        // The data also keeps the intents of several books apart.
        val open = Intent(context, MainActivity::class.java).setData(uri).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_book)
            .setContentTitle(title)
            .setContentText(context.getString(R.string.ready_to_read))
            .setContentIntent(
                PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE),
            )
            .setAutoCancel(true)
            .build()
        manager.notify(uri.toString(), ID, notification)
    }

    fun cancel(uri: Uri) =
        NotificationManagerCompat.from(context).cancel(uri.toString(), ID)

    private companion object {
        const val CHANNEL = "ready"
        const val ID = 2
    }
}
