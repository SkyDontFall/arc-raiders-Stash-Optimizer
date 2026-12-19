package com.stashoptimizer.data.state

import androidx.room.withTransaction
import com.stashoptimizer.core.model.Accepts
import com.stashoptimizer.core.model.ExtraItem
import com.stashoptimizer.core.model.FurnitureType
import com.stashoptimizer.core.model.OwnedFurniture
import com.stashoptimizer.core.model.UserState
import com.stashoptimizer.data.db.BenchLevelEntity
import com.stashoptimizer.data.db.DoneGoalEntity
import com.stashoptimizer.data.db.ExtraItemEntity
import com.stashoptimizer.data.db.FurnitureTypeEntity
import com.stashoptimizer.data.db.GoalTickEntity
import com.stashoptimizer.data.db.IdOverrideEntity
import com.stashoptimizer.data.db.KeepEntity
import com.stashoptimizer.data.db.NeverEntity
import com.stashoptimizer.data.db.OwnedFurnitureEntity
import com.stashoptimizer.data.db.StashDatabase
import com.stashoptimizer.data.db.StashEntryEntity
import com.stashoptimizer.data.db.StoredEntryEntity
import com.stashoptimizer.data.db.UserSettingsEntity
import com.stashoptimizer.data.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

data class UndoInfo(val depth: Int, val lastLabel: String?)

/**
 * Your stash, goals, furniture and choices, stored in Room. Every change goes through [update], which keeps an
 * undo snapshot of the last [MAX_UNDO] changes.
 */
@Singleton
class StateRepository @Inject constructor(
    private val db: StashDatabase,
    @ApplicationScope scope: CoroutineScope,
) {
    private val dao = db.user()
    private val mutex = Mutex()
    private val undo = ArrayDeque<Pair<String, UserState>>()
    private val _undoInfo = MutableStateFlow(UndoInfo(0, null))
    val undoInfo: StateFlow<UndoInfo> = _undoInfo.asStateFlow()

    val state: StateFlow<UserState?> = db.invalidationTracker.createFlow(*StashDatabase.USER_TABLES)
        .map { load() }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val stateFlow: Flow<UserState> = state.filterNotNull()

    suspend fun current(): UserState = state.value ?: stateFlow.first()

    /** Seeds the furniture catalogue on first launch. */
    suspend fun ensureSeeded() = mutex.withLock {
        db.withTransaction {
            if (dao.settings() == null) dao.setSettings(UserSettingsEntity(0, UserState.DEFAULT_CAPACITY, includeGear = false))
            if (dao.furnitureTypes().isEmpty()) writeFurnitureTypes(FurnitureType.DEFAULTS)
        }
    }

    /**
     * Applies [transform] to the current state and saves what changed. Returns false when nothing changed.
     * [label] names the change for "Undo".
     */
    suspend fun update(label: String, undoable: Boolean = true, transform: (UserState) -> UserState): Boolean = mutex.withLock {
        val old = load()
        val new = transform(old)
        if (new == old) return@withLock false
        write(old, new)
        if (undoable) {
            undo.addLast(label to old)
            while (undo.size > MAX_UNDO) undo.removeFirst()
            publishUndo()
        }
        true
    }

    /** Restores the state before the last change. Returns the change's label, or null if there was nothing to undo. */
    suspend fun undo(): String? = mutex.withLock {
        val (label, previous) = undo.removeLastOrNull() ?: return@withLock null
        write(load(), previous)
        publishUndo()
        label
    }

    private fun publishUndo() {
        _undoInfo.value = UndoInfo(undo.size, undo.lastOrNull()?.first)
    }

    private suspend fun load(): UserState = db.withTransaction {
        val settings = dao.settings()
        UserState(
            inventory = dao.stash().associate { it.itemId to it.qty },
            stored = dao.stored().associate { it.itemId to it.qty },
            keep = dao.keep().associate { it.itemId to it.qty },
            never = dao.never().mapTo(LinkedHashSet()) { it.itemId },
            goals = dao.goals().mapTo(LinkedHashSet()) { it.goalId },
            capacity = settings?.capacity ?: UserState.DEFAULT_CAPACITY,
            furniture = dao.ownedFurniture().map { OwnedFurniture(it.id, it.typeKey) },
            furnitureTypes = dao.furnitureTypes().map { e ->
                FurnitureType(e.key, e.name, e.slots, e.accepts.mapNotNullTo(LinkedHashSet()) { a -> runCatching { Accepts.valueOf(a) }.getOrNull() })
            }.ifEmpty { FurnitureType.DEFAULTS },
            benchLevels = dao.benchLevels().associate { it.benchId to it.level },
            includeGear = settings?.includeGear ?: false,
            extraItems = dao.extraItems().associate { it.id to ExtraItem(it.name, it.type, it.value, it.stackSize) },
            doneGoals = dao.doneGoals().mapTo(LinkedHashSet()) { it.goalId },
            idOverrides = dao.idOverrides().associate { it.foreignKey to it.itemId },
        )
    }

    /** Rewrites only the tables whose part of the state changed. */
    private suspend fun write(old: UserState, new: UserState) = db.withTransaction {
        if (old.inventory != new.inventory) {
            dao.clearStash(); dao.insertStash(new.inventory.filterValues { it > 0 }.map { StashEntryEntity(it.key, it.value) })
        }
        if (old.stored != new.stored) {
            dao.clearStored(); dao.insertStored(new.stored.filterValues { it > 0 }.map { StoredEntryEntity(it.key, it.value) })
        }
        if (old.keep != new.keep) {
            dao.clearKeep(); dao.insertKeep(new.keep.filterValues { it > 0 }.map { KeepEntity(it.key, it.value) })
        }
        if (old.never != new.never) {
            dao.clearNever(); dao.insertNever(new.never.map { NeverEntity(it) })
        }
        if (old.goals != new.goals) {
            dao.clearGoals(); dao.insertGoals(new.goals.map { GoalTickEntity(it) })
        }
        if (old.furniture != new.furniture) {
            dao.clearOwnedFurniture()
            dao.insertOwnedFurniture(new.furniture.mapIndexed { i, f -> OwnedFurnitureEntity(f.id, f.typeKey, i) })
        }
        if (old.furnitureTypes != new.furnitureTypes) writeFurnitureTypes(new.furnitureTypes)
        if (old.benchLevels != new.benchLevels) {
            dao.clearBenchLevels(); dao.insertBenchLevels(new.benchLevels.map { BenchLevelEntity(it.key, it.value) })
        }
        if (old.doneGoals != new.doneGoals) {
            dao.clearDoneGoals(); dao.insertDoneGoals(new.doneGoals.map { DoneGoalEntity(it) })
        }
        if (old.idOverrides != new.idOverrides) {
            dao.clearIdOverrides(); dao.insertIdOverrides(new.idOverrides.map { IdOverrideEntity(it.key, it.value) })
        }
        if (old.extraItems != new.extraItems) {
            dao.clearExtraItems()
            dao.insertExtraItems(new.extraItems.map { (id, x) -> ExtraItemEntity(id, x.name, x.type, x.value, x.stackSize) })
        }
        if (old.capacity != new.capacity || old.includeGear != new.includeGear) {
            dao.setSettings(UserSettingsEntity(0, new.capacity, new.includeGear))
        }
    }

    private suspend fun writeFurnitureTypes(types: List<FurnitureType>) {
        dao.clearFurnitureTypes()
        dao.insertFurnitureTypes(types.mapIndexed { i, t -> FurnitureTypeEntity(t.key, t.name, t.slots, t.accepts.map { it.name }, i) })
    }

    companion object {
        const val MAX_UNDO = 40
    }
}
