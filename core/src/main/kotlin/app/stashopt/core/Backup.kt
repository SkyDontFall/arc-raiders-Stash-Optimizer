package app.stashopt.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One account in a backup. */
@Serializable
data class ProfileState(val id: String, val name: String, val state: AppState)

/**
 * Backup file: everything except keys. Has a format version and is fully re-validated on restore.
 * Version 2 adds every account in [profiles]; [state] stays the open account's, so version 1
 * readers and files keep working.
 */
@Serializable
data class BackupFile(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val savedAt: Long = 0,
    val state: AppState,
    val profiles: List<ProfileState> = emptyList(),
    val active: String = Profiles.MAIN,
) {
    companion object { const val FORMAT = "stash-optimizer-backup"; const val VERSION = 2 }
}

object Backup {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }

    /** A one-account backup (as version 1 wrote). */
    fun encode(s: AppState, now: Long): String = json.encodeToString(BackupFile.serializer(), BackupFile(savedAt = now, state = s))

    /** Every account. [active] is the open one; its state also goes in [BackupFile.state]. */
    fun encodeAll(profiles: List<ProfileState>, active: String, now: Long): String {
        val open = profiles.firstOrNull { it.id == active } ?: profiles.first()
        return json.encodeToString(BackupFile.serializer(), BackupFile(savedAt = now, state = open.state, profiles = profiles, active = open.id))
    }

    sealed interface Result {
        /** [profiles] is empty for an old one-account backup: restore [state] into the open account. */
        data class Ok(val state: AppState, val savedAt: Long, val profiles: List<ProfileState> = emptyList(), val active: String = Profiles.MAIN) : Result
        data class Bad(val why: String) : Result
    }

    fun decode(text: String, data: GameData?): Result {
        if (text.length > Limits.MAX_BACKUP_BYTES) return Result.Bad("That file is too big to be a backup from this app.")
        val b = try { json.decodeFromString(BackupFile.serializer(), text) } catch (e: Exception) {
            return Result.Bad("That file isn't a backup from this app, or it is damaged.")
        }
        if (b.format != BackupFile.FORMAT) return Result.Bad("That file isn't a backup from this app.")
        if (b.version > BackupFile.VERSION) return Result.Bad("That backup was made by a newer version of the app.")
        val list = Profiles.clean(ProfileList(b.profiles.map { Profile(it.id, it.name) }.ifEmpty { listOf(Profile(Profiles.MAIN, Profiles.MAIN_NAME)) }, b.active))
        val profiles = if (b.profiles.isEmpty()) emptyList() else list.profiles.map { p ->
            ProfileState(p.id, p.name, StateSanitizer.clean(b.profiles.firstOrNull { it.id == p.id }?.state ?: b.state, data))
        }
        return Result.Ok(StateSanitizer.clean(b.state, data), b.savedAt.coerceAtLeast(0), profiles, if (profiles.isEmpty()) Profiles.MAIN else list.active)
    }
}
