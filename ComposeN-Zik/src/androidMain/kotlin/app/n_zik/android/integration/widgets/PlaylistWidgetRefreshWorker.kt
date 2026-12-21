package app.n_zik.android.integration.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.data.backup.startup.awaitLibraryReadyForWork
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.integration.widgets.playlist.PlaylistWidgetManager

/** Refreshes installed library widgets after a startup recovery, even across process restarts. */
internal class PlaylistWidgetRefreshWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!context.awaitLibraryReadyForWork() || Database.isClosed) return Result.retry()

        return withContext(NzikDispatchers.DATA) {
            try {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, PlaylistWidgetReceiver::class.java))
                val complete = publishHomeWidgets(context, manager)
                if (ids.isNotEmpty()) PlaylistWidgetManager.refreshIdleWidgets(context, manager, ids)
                if (complete) Result.success() else Result.retry()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("PlaylistWidget").w("Refresh failed (%s)", error.javaClass.simpleName)
                Result.retry()
            }
        }
    }

    companion object {
        internal const val WORK_NAME = "playlist-widget-refresh-after-library-startup"

        /** Coalesces broadcasts and reloads the current widget sizes when the job runs. */
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<PlaylistWidgetRefreshWorker>().build(),
            )
        }
    }
}
