package app.stashopt.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Backup file: everything except keys. Has a format version and is fully re-validated on restore. */
@Serializable
data class BackupFile(val format: String = FORMAT, val version: Int = VERSION, val savedAt: Long = 0, val state: AppState) {
    companion object { const val FORMAT = "stash-optimizer-backup"; const val VERSION = 1 }
}

object Backup {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }

    fun encode(s: AppState, now: Long): String = json.encodeToString(BackupFile.serializer(), BackupFile(savedAt = now, state = s))

    sealed interface Result {
        data class Ok(val state: AppState, val savedAt: Long) : Result
        data class Bad(val why: String) : Result
    }

    fun decode(text: String, data: GameData?): Result {
        if (text.length > Limits.MAX_BACKUP_BYTES) return Result.Bad("That file is too big to be a backup from this app.")
        val b = try { json.decodeFromString(BackupFile.serializer(), text) } catch (e: Exception) {
            return Result.Bad("That file isn't a backup from this app, or it is damaged.")
        }
        if (b.format != BackupFile.FORMAT) return Result.Bad("That file isn't a backup from this app.")
        if (b.version > BackupFile.VERSION) return Result.Bad("That backup was made by a newer version of the app.")
        return Result.Ok(StateSanitizer.clean(b.state, data), b.savedAt.coerceAtLeast(0))
    }
}
