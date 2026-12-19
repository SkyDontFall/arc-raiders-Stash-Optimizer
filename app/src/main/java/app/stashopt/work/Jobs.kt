package app.stashopt.work

import android.content.Context
import androidx.work.*
import app.stashopt.repo
import app.stashopt.widget.StashWidget
import androidx.glance.appwidget.updateAll
import java.util.concurrent.TimeUnit

object Jobs {
    private const val SYNC = "stash-sync"
    private const val REFRESH = "game-data-refresh"

    fun scheduleWeeklyRefresh(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<GameDataWorker>(7, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(1, TimeUnit.DAYS)
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(REFRESH, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun setBackgroundSync(ctx: Context, on: Boolean, unmeteredOnly: Boolean) {
        val wm = WorkManager.getInstance(ctx)
        if (!on) { wm.cancelUniqueWork(SYNC); return }
        val req = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (unmeteredOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(SYNC, ExistingPeriodicWorkPolicy.UPDATE, req)
    }
}

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = try {
        applicationContext.repo.backgroundSync()
        StashWidget().updateAll(applicationContext)
        Result.success()
    } catch (e: Exception) {
        if (runAttemptCount < 2) Result.retry() else Result.failure()
    }
}

class GameDataWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = try {
        applicationContext.repo.refreshGameData { }
        Result.success()
    } catch (e: Exception) {
        if (runAttemptCount < 2) Result.retry() else Result.failure()
    }
}
