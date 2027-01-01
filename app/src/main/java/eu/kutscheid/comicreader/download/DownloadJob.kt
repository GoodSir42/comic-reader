package eu.kutscheid.comicreader.download

import android.app.Notification
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import co.touchlab.kermit.Logger
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

private val log = Logger.withTag("DownloadJob")

/**
 * Keeps the app running and shows a notification for as long as [Downloads] has work to do. This is
 * a data transfer started by the user, which Android knows since version 14. See [DownloadService]
 * for older versions.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class DownloadJob : JobService() {
    private val scope = MainScope()
    private val downloads: Downloads by inject()
    private val notification: DownloadNotification by inject()
    private var updates: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        // Over already, or the process was stopped and the download with it.
        if (downloads.current.value == null) return false
        fun show(notification: Notification) = setNotification(
            params, DownloadNotification.ID, notification, JOB_END_NOTIFICATION_POLICY_REMOVE,
        )
        show(notification.current()) // Required at once.
        updates?.cancel()
        updates = scope.launch {
            notification.follow(::show)
            jobFinished(params, false)
        }
        return true
    }

    /** E.g. without a network. The download itself goes on or fails; if it goes on, so does this. */
    override fun onStopJob(params: JobParameters): Boolean {
        log.i { "Stopped, reason ${params.stopReason}" }
        updates?.cancel()
        return downloads.current.value != null
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    companion object {
        internal const val ID = 1

        /** Replaces the job of a previous download. */
        internal fun start(context: Context) {
            val job = JobInfo.Builder(ID, ComponentName(context, DownloadJob::class.java))
                .setUserInitiated(true)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .build()
            val result = context.getSystemService(JobScheduler::class.java).schedule(job)
            // Not allowed from the background. The download runs for as long as the app does.
            if (result != JobScheduler.RESULT_SUCCESS) log.w { "Cannot keep the app running" }
        }
    }
}
