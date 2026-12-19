package com.stashoptimizer.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.stashoptimizer.data.db.MIGRATION_1_2
import com.stashoptimizer.data.db.StashDatabase
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Builds a real version-1 database from Room's exported schema (schemas/…/1.json), fills it like an installed app
 * would have, then opens it with the current database and MIGRATION_1_2. Room checks every table against version 2,
 * so a wrong column or a missed table fails here.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "migration-test.db"

    @After fun tearDown() {
        context.deleteDatabase(name)
    }

    @Test fun version1DatabaseMigratesAndKeepsYourData() = runBlocking {
        val schema = Json.parseToJsonElement(File("schemas/com.stashoptimizer.data.db.StashDatabase/1.json").readText())
            .jsonObject.getValue("database").jsonObject
        context.deleteDatabase(name)
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name).apply { parentFile?.mkdirs() }, null).use { db ->
            for (e in schema.getValue("entities").jsonArray) {
                val o = e as JsonObject
                db.execSQL(o.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", o.getValue("tableName").jsonPrimitive.content))
            }
            for (q in (schema.getValue("setupQueries") as JsonArray)) db.execSQL(q.jsonPrimitive.content)
            db.execSQL("INSERT INTO stash (itemId, qty) VALUES ('metal_parts', 40), ('wires', 12)")
            db.execSQL("INSERT INTO ticked_goals (goalId) VALUES ('h_refiner_1')")
            db.execSQL("INSERT INTO user_settings (id, capacity, includeGear, useArcNeeds) VALUES (0, 88, 1, 1)")
            db.execSQL("INSERT INTO arc_needs (itemId, qty) VALUES ('wires', 50)")
            db.execSQL(
                "INSERT INTO sync_snapshots (id, takenAt, readFromGameAt, capacity, stash, moduleLevels, needs) " +
                    "VALUES (1, 1000, 900, 88, '{\"wires\":12}', '{\"refiner\":1}', '{\"wires\":50}')",
            )
            db.version = 1
        }

        val db = Room.databaseBuilder(context, StashDatabase::class.java, name).addMigrations(MIGRATION_1_2).build()
        try {
            val user = db.user()
            assertEquals(mapOf("metal_parts" to 40, "wires" to 12), user.stash().associate { it.itemId to it.qty })
            assertEquals(listOf("h_refiner_1"), user.goals().map { it.goalId })
            val settings = user.settings()!!
            assertEquals(88, settings.capacity)
            assertTrue(settings.includeGear)
            assertTrue(user.doneGoals().isEmpty())
            assertTrue(user.idOverrides().isEmpty())
            val snap = db.snapshots().latest()!!
            assertEquals(1000L, snap.takenAt)
            assertEquals(mapOf("wires" to 12), snap.stash)
            // The new tables work.
            user.insertDoneGoals(listOf(com.stashoptimizer.data.db.DoneGoalEntity("h_refiner_1")))
            assertEquals(listOf("h_refiner_1"), user.doneGoals().map { it.goalId })
        } finally {
            db.close()
        }
    }
}
