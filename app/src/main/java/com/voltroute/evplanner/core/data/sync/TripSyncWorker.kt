package com.voltroute.evplanner.core.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.voltroute.evplanner.VoltRouteApplication

/**
 * WorkManager background sync worker reconciling pending Room trip edits/tombstones
 * with Cloud Firestore whenever the device has network connectivity.
 */
class TripSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? VoltRouteApplication ?: return Result.success()
        return runCatching {
            app.container.tripSyncRepository.syncNow()
            Result.success()
        }.getOrElse {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "voltroute_trip_history_sync"
    }
}
