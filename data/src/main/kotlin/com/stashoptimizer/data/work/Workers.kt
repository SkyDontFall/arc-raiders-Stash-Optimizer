package com.stashoptimizer.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.stashoptimizer.data.arc.ArcError
import com.stashoptimizer.data.arc.ArcSyncRepository
import com.stashoptimizer.data.gamedata.GameDataRepository
import com.stashoptimizer.data.gamedata.RefreshResult
import com.stashoptimizer.data.prefs.SyncNetwork
import com.stashoptimizer.data.state.StateRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Every 6 hours: pull the stash and progress from ARC Tracker and replace the saved stash. */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val sync: ArcSyncRepository,
    private val gameData: GameDataRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        gameData.ensureLoaded()
        return when (sync.syncNow()) {
            null -> Result.success()
            ArcError.Offline, is ArcError.Unavailable, is ArcError.Server -> Result.retry()
            else -> Result.failure() // bad key, missing scope, rate limit: the next run tries again
        }
    }
}

/** Weekly: re-download game data from GitHub when it changed. */
@HiltWorker
class GameDataWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val gameData: GameDataRepository,
    private val state: StateRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        gameData.ensureLoaded()
        val s = state.current()
        return when (gameData.refresh(force = false, neededIds = s.inventory.keys + s.extraItems.keys)) {
            is RefreshResult.Failed -> Result.retry()
            else -> Result.success()
        }
    }
}

@Singleton
class WorkScheduler @Inject constructor(private val work: WorkManager) {
    fun setBackgroundSync(on: Boolean, network: SyncNetwork) {
        if (!on) {
            work.cancelUniqueWork(SYNC)
            return
        }
        val req = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (network == SyncNetwork.UNMETERED) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .build(),
            )
            .setInitialDelay(15, TimeUnit.MINUTES)
            .build()
        work.enqueueUniquePeriodicWork(SYNC, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun scheduleGameDataRefresh() {
        val req = PeriodicWorkRequestBuilder<GameDataWorker>(7, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresBatteryNotLow(true).build())
            .setInitialDelay(1, TimeUnit.DAYS)
            .build()
        work.enqueueUniquePeriodicWork(GAME_DATA, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    companion object {
        const val SYNC = "arc-tracker-sync"
        const val GAME_DATA = "game-data-refresh"
    }
}
