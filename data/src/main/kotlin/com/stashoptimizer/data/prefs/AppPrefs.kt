package com.stashoptimizer.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.appPrefs: DataStore<Preferences> by preferencesDataStore(name = "app_prefs")

enum class SyncNetwork(val label: String) { ANY("Any network"), UNMETERED("Wi-Fi only") }

data class AppSettings(
    val backgroundSync: Boolean = false,
    val syncNetwork: SyncNetwork = SyncNetwork.UNMETERED,
    val firstLaunchDone: Boolean = false,
    /** When the app last synced from ARC Tracker. */
    val lastSyncAt: Long? = null,
    /** When the ARC Tracker app last read the stash from the game (falls back to the sync time). */
    val readFromGameAt: Long? = null,
    val lastSyncError: String? = null,
    val lastGameDataCheck: Long? = null,
)

/** Plain (not secret) preferences. Keys live in [com.stashoptimizer.data.keys.SecureKeyStore]. */
@Singleton
class AppPrefs @Inject constructor(@ApplicationContext context: Context) {
    private val store = context.appPrefs
    private val mapSer = MapSerializer(String.serializer(), String.serializer())

    private object K {
        val backgroundSync = booleanPreferencesKey("background_sync")
        val syncNetwork = stringPreferencesKey("sync_network")
        val firstLaunchDone = booleanPreferencesKey("first_launch_done")
        val lastSyncAt = longPreferencesKey("last_sync_at")
        val readFromGameAt = longPreferencesKey("read_from_game_at")
        val lastSyncError = stringPreferencesKey("last_sync_error")
        val lastGameDataCheck = longPreferencesKey("last_game_data_check")
        val treeHashes = stringPreferencesKey("game_data_tree_hashes")
    }

    val settings: Flow<AppSettings> = store.data.map { p ->
        AppSettings(
            backgroundSync = p[K.backgroundSync] ?: false,
            syncNetwork = p[K.syncNetwork]?.let { runCatching { SyncNetwork.valueOf(it) }.getOrNull() } ?: SyncNetwork.UNMETERED,
            firstLaunchDone = p[K.firstLaunchDone] ?: false,
            lastSyncAt = p[K.lastSyncAt],
            readFromGameAt = p[K.readFromGameAt],
            lastSyncError = p[K.lastSyncError],
            lastGameDataCheck = p[K.lastGameDataCheck],
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setBackgroundSync(on: Boolean) = store.edit { it[K.backgroundSync] = on }
    suspend fun setSyncNetwork(n: SyncNetwork) = store.edit { it[K.syncNetwork] = n.name }
    suspend fun setFirstLaunchDone() = store.edit { it[K.firstLaunchDone] = true }

    suspend fun recordSync(at: Long, readFromGameAt: Long?) = store.edit {
        it[K.lastSyncAt] = at
        it[K.readFromGameAt] = readFromGameAt ?: at
        it.remove(K.lastSyncError)
    }

    suspend fun recordSyncError(message: String) = store.edit { it[K.lastSyncError] = message }

    suspend fun treeHashes(): Map<String, String> = store.data.first()[K.treeHashes]
        ?.let { runCatching { Json.decodeFromString(mapSer, it) }.getOrNull() } ?: emptyMap()

    suspend fun setTreeHashes(h: Map<String, String>, checkedAt: Long) = store.edit {
        it[K.treeHashes] = Json.encodeToString(mapSer, h)
        it[K.lastGameDataCheck] = checkedAt
    }

    suspend fun clearTreeHashes() = store.edit { it.remove(K.treeHashes) }
}
