package io.github.themoeman.stepmaniahealthsync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/** Background sync, run every 6 hours when automatic sync is on. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        try {
            Sync.run(applicationContext, trigger = "background")
            Result.success()
        } catch (e: Exception) {
            SyncPrefs(applicationContext).lastResult = "Background sync failed: ${e.message}"
            Result.retry()
        }
}
