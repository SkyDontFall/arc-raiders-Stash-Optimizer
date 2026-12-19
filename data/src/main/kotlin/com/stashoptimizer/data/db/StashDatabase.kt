package com.stashoptimizer.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        ItemEntity::class, WorkshopModuleEntity::class, WorkshopLevelCostEntity::class, QuestEntity::class,
        QuestItemEntity::class, ProjectEntity::class, ProjectPhaseEntity::class, ProjectPhaseCostEntity::class,
        BenchNameEntity::class, GameDataMetaEntity::class,
        StashEntryEntity::class, StoredEntryEntity::class, KeepEntity::class, NeverEntity::class, GoalTickEntity::class,
        FurnitureTypeEntity::class, OwnedFurnitureEntity::class, BenchLevelEntity::class, DoneGoalEntity::class,
        IdOverrideEntity::class, ExtraItemEntity::class, UserSettingsEntity::class, SyncSnapshotEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class StashDatabase : RoomDatabase() {
    abstract fun gameData(): GameDataDao
    abstract fun user(): UserDao
    abstract fun snapshots(): SnapshotDao

    companion object {
        const val NAME = "stash.db"
        val GAME_TABLES = arrayOf(
            "items", "workshop_modules", "workshop_level_costs", "quests", "quest_items", "projects",
            "project_phases", "project_phase_costs", "bench_names", "game_data_meta",
        )
        val USER_TABLES = arrayOf(
            "stash", "outpost_stored", "keep_at_least", "never_suggest", "ticked_goals", "furniture_types",
            "owned_furniture", "bench_levels", "done_goals", "id_overrides", "extra_items", "user_settings",
        )
    }
}
