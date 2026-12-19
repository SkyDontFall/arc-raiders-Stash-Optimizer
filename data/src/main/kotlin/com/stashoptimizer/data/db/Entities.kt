package com.stashoptimizer.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

// ---- Game data (replaced as a whole on import or refresh) ----

@Entity(tableName = "items")
data class ItemEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val rarity: String?,
    val value: Int,
    val stackSize: Int,
    val recipe: Map<String, Int>,
    val craftQuantity: Int,
    val craftBench: List<String>,
    val stationLevelRequired: Int,
    val recyclesInto: Map<String, Int>,
    val questItem: Boolean,
)

@Entity(tableName = "workshop_modules")
data class WorkshopModuleEntity(@PrimaryKey val id: String, val name: String, val maxLevel: Int)

@Entity(tableName = "workshop_level_costs", primaryKeys = ["moduleId", "level", "itemId"])
data class WorkshopLevelCostEntity(val moduleId: String, val level: Int, val itemId: String, val qty: Int)

@Entity(tableName = "quests")
data class QuestEntity(@PrimaryKey val id: String, val name: String)

@Entity(tableName = "quest_items", primaryKeys = ["questId", "itemId"])
data class QuestItemEntity(val questId: String, val itemId: String, val qty: Int)

@Entity(tableName = "projects")
data class ProjectEntity(@PrimaryKey val id: String, val name: String, val position: Int)

@Entity(tableName = "project_phases", primaryKeys = ["projectId", "phase"])
data class ProjectPhaseEntity(val projectId: String, val phase: Int, val name: String)

@Entity(tableName = "project_phase_costs", primaryKeys = ["projectId", "phase", "itemId"])
data class ProjectPhaseCostEntity(val projectId: String, val phase: Int, val itemId: String, val qty: Int)

@Entity(tableName = "bench_names")
data class BenchNameEntity(@PrimaryKey val id: String, val name: String)

@Entity(tableName = "game_data_meta")
data class GameDataMetaEntity(
    @PrimaryKey val id: Int = 0,
    val source: String,
    val builtAt: String,
    val importedAt: Long,
    val fromBundle: Boolean,
)

// ---- Your data ----

@Entity(tableName = "stash")
data class StashEntryEntity(@PrimaryKey val itemId: String, val qty: Int)

@Entity(tableName = "outpost_stored")
data class StoredEntryEntity(@PrimaryKey val itemId: String, val qty: Int)

@Entity(tableName = "keep_at_least")
data class KeepEntity(@PrimaryKey val itemId: String, val qty: Int)

@Entity(tableName = "never_suggest")
data class NeverEntity(@PrimaryKey val itemId: String)

@Entity(tableName = "ticked_goals")
data class GoalTickEntity(@PrimaryKey val goalId: String)

@Entity(tableName = "furniture_types")
data class FurnitureTypeEntity(
    @PrimaryKey val key: String,
    val name: String,
    val slots: Int,
    val accepts: List<String>,
    val position: Int,
)

@Entity(tableName = "owned_furniture")
data class OwnedFurnitureEntity(@PrimaryKey val id: Long, val typeKey: String, val position: Int)

@Entity(tableName = "bench_levels")
data class BenchLevelEntity(@PrimaryKey val benchId: String, val level: Int)

@Entity(tableName = "done_goals")
data class DoneGoalEntity(@PrimaryKey val goalId: String)

/** A stash item matched by hand: an ARC Tracker id (or "name:…") to the item it means. */
@Entity(tableName = "id_overrides")
data class IdOverrideEntity(@PrimaryKey val foreignKey: String, val itemId: String)

@Entity(tableName = "extra_items")
data class ExtraItemEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val value: Int,
    val stackSize: Int,
)

@Entity(tableName = "user_settings")
data class UserSettingsEntity(
    @PrimaryKey val id: Int = 0,
    val capacity: Int,
    val includeGear: Boolean,
)

/** One ARC Tracker stash sync, kept as a snapshot with its timestamp. */
@Entity(tableName = "sync_snapshots")
data class SyncSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val takenAt: Long,
    val readFromGameAt: Long?,
    val capacity: Int?,
    val stash: Map<String, Int>,
)
