package com.stashoptimizer.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Version 2: ARC Tracker is only used for the stash.
 * - Adds goals marked done in the app and stash items matched by hand.
 * - Drops what ARC Tracker progress used to need: the arc_needs table, user_settings.useArcNeeds and the module
 *   levels and needs kept with each sync snapshot (the snapshots themselves are kept).
 * Game data tables are unchanged: on the next launch the app sees game data from before MetaForge and re-imports.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `done_goals` (`goalId` TEXT NOT NULL, PRIMARY KEY(`goalId`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `id_overrides` (`foreignKey` TEXT NOT NULL, `itemId` TEXT NOT NULL, PRIMARY KEY(`foreignKey`))")
        db.execSQL("DROP TABLE IF EXISTS `arc_needs`")

        db.execSQL("CREATE TABLE IF NOT EXISTS `user_settings_new` (`id` INTEGER NOT NULL, `capacity` INTEGER NOT NULL, `includeGear` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("INSERT INTO `user_settings_new` (`id`, `capacity`, `includeGear`) SELECT `id`, `capacity`, `includeGear` FROM `user_settings`")
        db.execSQL("DROP TABLE `user_settings`")
        db.execSQL("ALTER TABLE `user_settings_new` RENAME TO `user_settings`")

        db.execSQL("CREATE TABLE IF NOT EXISTS `sync_snapshots_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `takenAt` INTEGER NOT NULL, `readFromGameAt` INTEGER, `capacity` INTEGER, `stash` TEXT NOT NULL)")
        db.execSQL("INSERT INTO `sync_snapshots_new` (`id`, `takenAt`, `readFromGameAt`, `capacity`, `stash`) SELECT `id`, `takenAt`, `readFromGameAt`, `capacity`, `stash` FROM `sync_snapshots`")
        db.execSQL("DROP TABLE `sync_snapshots`")
        db.execSQL("ALTER TABLE `sync_snapshots_new` RENAME TO `sync_snapshots`")
    }
}
