package com.stashoptimizer.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GameDataDao {
    @Query("SELECT * FROM items ORDER BY id") suspend fun items(): List<ItemEntity>
    @Query("SELECT * FROM workshop_modules ORDER BY id") suspend fun modules(): List<WorkshopModuleEntity>
    @Query("SELECT * FROM workshop_level_costs") suspend fun levelCosts(): List<WorkshopLevelCostEntity>
    @Query("SELECT * FROM quests ORDER BY id") suspend fun quests(): List<QuestEntity>
    @Query("SELECT * FROM quest_items") suspend fun questItems(): List<QuestItemEntity>
    @Query("SELECT * FROM projects ORDER BY position") suspend fun projects(): List<ProjectEntity>
    @Query("SELECT * FROM project_phases ORDER BY projectId, phase") suspend fun projectPhases(): List<ProjectPhaseEntity>
    @Query("SELECT * FROM project_phase_costs") suspend fun projectPhaseCosts(): List<ProjectPhaseCostEntity>
    @Query("SELECT * FROM bench_names") suspend fun benchNames(): List<BenchNameEntity>
    @Query("SELECT * FROM game_data_meta WHERE id = 0") suspend fun meta(): GameDataMetaEntity?
    @Query("SELECT * FROM game_data_meta WHERE id = 0") fun observeMeta(): Flow<GameDataMetaEntity?>

    @Query("DELETE FROM items") suspend fun clearItems()
    @Query("DELETE FROM workshop_modules") suspend fun clearModules()
    @Query("DELETE FROM workshop_level_costs") suspend fun clearLevelCosts()
    @Query("DELETE FROM quests") suspend fun clearQuests()
    @Query("DELETE FROM quest_items") suspend fun clearQuestItems()
    @Query("DELETE FROM projects") suspend fun clearProjects()
    @Query("DELETE FROM project_phases") suspend fun clearProjectPhases()
    @Query("DELETE FROM project_phase_costs") suspend fun clearProjectPhaseCosts()
    @Query("DELETE FROM bench_names") suspend fun clearBenchNames()

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertItems(v: List<ItemEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertModules(v: List<WorkshopModuleEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertLevelCosts(v: List<WorkshopLevelCostEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertQuests(v: List<QuestEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertQuestItems(v: List<QuestItemEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertProjects(v: List<ProjectEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertProjectPhases(v: List<ProjectPhaseEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertProjectPhaseCosts(v: List<ProjectPhaseCostEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertBenchNames(v: List<BenchNameEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun setMeta(v: GameDataMetaEntity)
}

@Dao
interface UserDao {
    @Query("SELECT * FROM stash") suspend fun stash(): List<StashEntryEntity>
    @Query("SELECT * FROM outpost_stored") suspend fun stored(): List<StoredEntryEntity>
    @Query("SELECT * FROM keep_at_least") suspend fun keep(): List<KeepEntity>
    @Query("SELECT * FROM never_suggest") suspend fun never(): List<NeverEntity>
    @Query("SELECT * FROM ticked_goals") suspend fun goals(): List<GoalTickEntity>
    @Query("SELECT * FROM furniture_types ORDER BY position") suspend fun furnitureTypes(): List<FurnitureTypeEntity>
    @Query("SELECT * FROM owned_furniture ORDER BY position") suspend fun ownedFurniture(): List<OwnedFurnitureEntity>
    @Query("SELECT * FROM bench_levels") suspend fun benchLevels(): List<BenchLevelEntity>
    @Query("SELECT * FROM done_goals") suspend fun doneGoals(): List<DoneGoalEntity>
    @Query("SELECT * FROM id_overrides") suspend fun idOverrides(): List<IdOverrideEntity>
    @Query("SELECT * FROM extra_items") suspend fun extraItems(): List<ExtraItemEntity>
    @Query("SELECT * FROM user_settings WHERE id = 0") suspend fun settings(): UserSettingsEntity?

    @Query("DELETE FROM stash") suspend fun clearStash()
    @Query("DELETE FROM outpost_stored") suspend fun clearStored()
    @Query("DELETE FROM keep_at_least") suspend fun clearKeep()
    @Query("DELETE FROM never_suggest") suspend fun clearNever()
    @Query("DELETE FROM ticked_goals") suspend fun clearGoals()
    @Query("DELETE FROM furniture_types") suspend fun clearFurnitureTypes()
    @Query("DELETE FROM owned_furniture") suspend fun clearOwnedFurniture()
    @Query("DELETE FROM bench_levels") suspend fun clearBenchLevels()
    @Query("DELETE FROM done_goals") suspend fun clearDoneGoals()
    @Query("DELETE FROM id_overrides") suspend fun clearIdOverrides()
    @Query("DELETE FROM extra_items") suspend fun clearExtraItems()

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertStash(v: List<StashEntryEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertStored(v: List<StoredEntryEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertKeep(v: List<KeepEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertNever(v: List<NeverEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertGoals(v: List<GoalTickEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertFurnitureTypes(v: List<FurnitureTypeEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertOwnedFurniture(v: List<OwnedFurnitureEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertBenchLevels(v: List<BenchLevelEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertDoneGoals(v: List<DoneGoalEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertIdOverrides(v: List<IdOverrideEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertExtraItems(v: List<ExtraItemEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun setSettings(v: UserSettingsEntity)
}

@Dao
interface SnapshotDao {
    @Insert suspend fun insert(s: SyncSnapshotEntity): Long
    @Query("SELECT * FROM sync_snapshots ORDER BY takenAt DESC LIMIT 1") fun observeLatest(): Flow<SyncSnapshotEntity?>
    @Query("SELECT * FROM sync_snapshots ORDER BY takenAt DESC LIMIT 1") suspend fun latest(): SyncSnapshotEntity?
    /** Keep the last 20 snapshots. */
    @Query("DELETE FROM sync_snapshots WHERE id NOT IN (SELECT id FROM sync_snapshots ORDER BY takenAt DESC LIMIT 20)")
    suspend fun prune()
}
