package com.example.system

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.CapitainDatabase
import com.example.godseye.SpatialDiskCache
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Deferred periodic maintenance worker powered by WorkManager:
 * purges expired scraper cache, prunes stale spatial disk cache files,
 * and refreshes home-screen widgets without keeping a foreground service alive.
 */
class CapitainMaintenanceWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return runCatching {
            val now = System.currentTimeMillis()
            val db = CapitainDatabase.getInstance(applicationContext)
            db.searchCacheDao().purgeExpired(now)

            val spatialCache = SpatialDiskCache(File(applicationContext.cacheDir, "spatial_cache"))
            spatialCache.pruneOlderThan(MAX_SPATIAL_CACHE_AGE_MS, now)

            CapitainWidgetProvider.refreshAll(applicationContext)
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "capitain_periodic_maintenance"
        private const val MAX_SPATIAL_CACHE_AGE_MS = 24L * 60L * 60L * 1_000L

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<CapitainMaintenanceWorker>(12, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            runCatching {
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        }
    }
}
