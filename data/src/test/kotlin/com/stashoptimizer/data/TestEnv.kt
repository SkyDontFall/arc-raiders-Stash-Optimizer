package com.stashoptimizer.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.stashoptimizer.core.model.UserState
import com.stashoptimizer.data.arc.ArcTrackerClient
import com.stashoptimizer.data.db.StashDatabase
import com.stashoptimizer.data.gamedata.CommunityGameData
import com.stashoptimizer.data.gamedata.GameDataRepository
import com.stashoptimizer.data.gamedata.MetaForgeClient
import com.stashoptimizer.data.keys.SecureKeyStore
import com.stashoptimizer.data.prefs.AppPrefs
import com.stashoptimizer.data.state.StateRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import retrofit2.Retrofit

/** A real app stack on an in-memory database, for Robolectric tests. Call [close] when done. */
class TestEnv(baseUrl: String = "https://arctracker.invalid/") {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db: StashDatabase = Room.inMemoryDatabaseBuilder(context, StashDatabase::class.java).build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val http = OkHttpClient()
    val arc = ArcTrackerClient(Retrofit.Builder().baseUrl(baseUrl).client(http).build())
    val prefs = AppPrefs(context)
    val state = StateRepository(db, scope)
    val keys = SecureKeyStore(context)
    val metaForge = MetaForgeClient(http, keys)
    val community = CommunityGameData(http)
    val gameData = GameDataRepository(context, db, metaForge, community, state, prefs)

    /** Points MetaForge and GitHub at a fake server. */
    fun useFakeServers(base: String) {
        metaForge.baseUrl = base.trimEnd('/') + "/api/arc-raiders"
        community.apiBase = base.trimEnd('/') + "/github-api"
        community.rawBase = base.trimEnd('/') + "/github-raw"
    }

    /** Waits (up to 5 s) until the shared state satisfies [check]. */
    suspend fun awaitState(check: (UserState) -> Boolean): UserState =
        withTimeout(5_000) { state.stateFlow.first(check) }

    fun close() {
        scope.cancel()
        db.close()
    }
}
