package com.asentence.todo.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.asentence.todo.ASentenceApplication
import java.util.concurrent.TimeUnit

/**
 * Low-power periodic fallback worker ensuring widget countdowns and the persistent notification
 * board stay synchronized even if an OEM battery manager kills idle background services.
 */
class SurfaceSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? ASentenceApplication ?: return Result.success()
        runCatching {
            app.container.sideEffects.refreshSurfaces()
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "surface_periodic_sync"

        fun ensureScheduled(context: Context, hasScheduledTasks: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!hasScheduledTasks) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<SurfaceSyncWorker>(
                15,
                TimeUnit.MINUTES,
            ).build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
