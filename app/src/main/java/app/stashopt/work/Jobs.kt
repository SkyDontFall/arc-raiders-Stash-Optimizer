package app.stashopt.work

import android.content.Context
import androidx.work.*
import app.stashopt.repo
import app.stashopt.ui.UiPrefs
import app.stashopt.widget.StashWidget
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

object Jobs {
    private const val SYNC = "stash-sync"
    private const val REFRESH = "game-data-refresh"

    fun scheduleWeeklyRefresh(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<GameDataWorker>(7, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            // The app fetches data itself when it opens after an install or update, so the
            // background job only needs to start a little later, not a day later.
            .setInitialDelay(1, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(REFRESH, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Whether the sync job is set up now, and whether only for Wi-Fi. */
    suspend fun backgroundSync(ctx: Context): UiPrefs.BgSync {
        val job = WorkManager.getInstance(ctx).getWorkInfosForUniqueWorkFlow(SYNC).first().firstOrNull { !it.state.isFinished }
        return UiPrefs.BgSync(job != null, job?.constraints?.requiredNetworkType == NetworkType.UNMETERED)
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
        val repo = applicationContext.repo
        repo.ensureLoaded()
        // Skip when the app refreshed within the last hour.
        if (System.currentTimeMillis() - repo.refreshStatus.value.lastOkAt > 60 * 60 * 1000L) repo.refreshGameData(app.stashopt.BuildConfig.VERSION_CODE) { }
        Result.success()
    } catch (e: Exception) {
        if (runAttemptCount < 2) Result.retry() else Result.failure()
    }
}
