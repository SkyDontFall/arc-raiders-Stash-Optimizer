package com.stashoptimizer.data.backup

import com.stashoptimizer.core.model.UserState
import com.stashoptimizer.data.gamedata.GameDataRepository
import com.stashoptimizer.data.state.StateRepository
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class BackupFile(
    @SerialName("app") val app: String = APP_ID,
    /** 2: item ids are MetaForge's. Version 1 files are moved over when restored. */
    val version: Int = 2,
    val exportedAt: Long,
    val state: UserState,
)

private const val APP_ID = "stash-optimizer"

/** Backup and Restore: everything except the keys, as one JSON file. */
@Singleton
class BackupManager @Inject constructor(private val state: StateRepository, private val gameData: GameDataRepository) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    suspend fun export(out: OutputStream) {
        val file = BackupFile(exportedAt = System.currentTimeMillis(), state = state.current())
        out.bufferedWriter().use { it.write(json.encodeToString(BackupFile.serializer(), file)) }
    }

    /** Returns null on success, or a plain-English reason the file couldn't be restored. */
    suspend fun restore(input: InputStream): String? {
        val text = runCatching { input.bufferedReader().use { it.readText() } }.getOrElse { return "That file couldn't be opened." }
        val file = runCatching { json.decodeFromString(BackupFile.serializer(), text) }.getOrElse {
            return "That isn't a Stash Optimizer backup file."
        }
        if (file.app != APP_ID) return "That isn't a Stash Optimizer backup file."
        state.update("Restore from backup") { file.state }
        // A backup from before MetaForge, or from older game data, uses older item ids.
        gameData.remapUserIds()
        return null
    }

    fun fileName(now: java.time.LocalDate = java.time.LocalDate.now()) = "stash-optimizer-backup-$now.json"
}
