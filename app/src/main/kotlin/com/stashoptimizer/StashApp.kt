package com.stashoptimizer

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.stashoptimizer.data.di.ApplicationScope
import com.stashoptimizer.data.gamedata.GameDataRepository
import com.stashoptimizer.data.prefs.AppPrefs
import com.stashoptimizer.data.state.StateRepository
import com.stashoptimizer.data.work.WorkScheduler
import com.stashoptimizer.widget.WidgetUpdater
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class StashApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var gameData: GameDataRepository
    @Inject lateinit var state: StateRepository
    @Inject lateinit var prefs: AppPrefs
    @Inject lateinit var scheduler: WorkScheduler
    @Inject lateinit var widgetUpdater: WidgetUpdater
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            state.ensureSeeded()
            gameData.ensureLoaded()
            scheduler.scheduleGameDataRefresh()
            val s = prefs.current()
            scheduler.setBackgroundSync(s.backgroundSync, s.syncNetwork)
        }
        widgetUpdater.start()
    }
}
