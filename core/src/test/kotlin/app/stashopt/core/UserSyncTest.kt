package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test

class UserSyncTest {
    private val items = listOf(
        GameItem("metal-parts", "Metal Parts", "Basic Material"),
        GameItem("bantam", "Bantam", "Weapon"),
        GameItem("bantam-blueprint", "Bantam Blueprint", "Blueprint"),
        GameItem("sheet-metal", "Sheet Metal", "Topside Material"),
        GameItem("sturdy-shelf", "Sturdy Shelf", "Furniture"),
    )
    private val req = mapOf("metal-parts" to 1)
    private val goals = listOf(
        Goal("q_doctors-orders", Groups.QUESTS, "Doctor's Orders (Lance)", req),
        Goal("q_clearer-skies", Groups.QUESTS, "Clearer Skies (Shani)", req),
        Goal("p_trophy_display_project_1", Groups.PROJECTS, "Trophy Display, phase 1: Roaming Threats", req),
        Goal("p_trophy_display_project_2", Groups.PROJECTS, "Trophy Display, phase 2: Soaring Menaces", req),
        Goal("p_trophy_display_project_3", Groups.PROJECTS, "Trophy Display, phase 3: Ferocious Foes", req),
        Goal("r_bantam-blueprint", Groups.RESEARCH, "Bantam Blueprint", req, k = "blueprint", lv = 1),
        Goal("o_outpost_room_2", Groups.OUTPOST, "Outpost: 2nd room", req),
        Goal("o_outpost_room_3", Groups.OUTPOST, "Outpost: 3rd room", req),
        Goal("o_outpost_room_4", Groups.OUTPOST, "Outpost: 4th room", req),
    )
    private val d = GameData(items, goals, emptyMap())

    @Test fun questsByIdOrNameWithFlags() {
        val body = """{"data":{"quests":[{"id":"doctors_orders","completed":true},{"name":"Clearer Skies","status":"in_progress"}]},"meta":{}}"""
        assertEquals(setOf("q_doctors-orders"), UserSync.doneQuests(body, goals, assumeDone = false))
        val completedOnly = """{"data":[{"title":"Clearer Skies"}]}"""
        assertEquals(setOf("q_clearer-skies"), UserSync.doneQuests(completedOnly, goals, assumeDone = true))
    }

    @Test fun projectPhasesFromCountsOrFlags() {
        assertEquals(setOf("p_trophy_display_project_1", "p_trophy_display_project_2"),
            UserSync.doneProjectPhases("""{"data":[{"id":"trophy_display_project","completedPhases":2}]}""", goals))
        assertEquals(setOf("p_trophy_display_project_3"),
            UserSync.doneProjectPhases("""{"data":{"projects":[{"name":"Trophy Display","phases":[{"completed":false},{"done":false},{"completed":true}]}]}}""", goals))
        assertEquals(setOf("p_trophy_display_project_1"),
            UserSync.doneProjectPhases("""{"data":[{"id":"trophy_display","currentPhase":2}]}""", goals))
    }

    @Test fun blueprints() {
        val (learned, done) = UserSync.learnedBlueprints("""{"data":{"blueprints":[{"id":"bantam_blueprint","name":"Bantam Blueprint","learned":true}]}}""", d, Matcher(items), false)
        assertEquals(setOf("bantam"), learned)
        assertEquals(setOf("r_bantam-blueprint"), done)
    }

    @Test fun profileAndRooms() {
        assertEquals("Raider" to 75, UserSync.profile("""{"data":{"username":"Raider","level":75}}"""))
        assertEquals(null to null, UserSync.profile("not json"))
        assertEquals(setOf("o_outpost_room_2", "o_outpost_room_3"), UserSync.outpostRoomsDone(3, goals))
        assertTrue(UserSync.outpostRoomsDone(1, goals).isEmpty())
    }

    @Test fun badInputIsHarmless() {
        assertTrue(UserSync.doneQuests("<html>", goals, true).isEmpty())
        assertTrue(UserSync.doneProjectPhases("[]", goals).isEmpty())
    }

    @Test fun furnitureGoals() {
        val w = WorkshopData(emptyList(), emptyList(), emptyList(), emptyList(), emptyMap(), emptyMap(), 0, "t",
            listOf(WsFurniture("sturdy_shelf", "Sturdy Shelf", "shelves", "R", mapOf("sheetmetal" to 25), 2, 1000)))
        val g = Workshop.furnitureGoals(w, Matcher(items)).single()
        assertEquals("f_sturdy_shelf", g.id); assertEquals("sturdy-shelf", g.item); assertEquals(mapOf("sheet-metal" to 25), g.req)
        assertEquals("Design: Research Station level 2, 1000 points", g.pre)
    }

    @Test fun questProgressAndMeProgress() {
        val body = """{"data":[{"id":"doctors_orders","objectives":[{"completed":true},{"completed":false},{"completed":true}]},{"name":"Clearer Skies","completedObjectives":2,"totalObjectives":7}]}"""
        assertEquals(mapOf("q_doctors-orders" to listOf(2, 3), "q_clearer-skies" to listOf(2, 7)), UserSync.questProgress(body, goals))
        val dg = goals + Goal("r_ornate-stash", Groups.RESEARCH, "Ornate Stash", req, k = "design", lv = 2)
        val (lvl, designs) = UserSync.meProgress("""{"data":{"player":{"level":75},"research":{"designs":["ornate_stash"]}}}""", dg)
        assertEquals(75, lvl); assertEquals(setOf("r_ornate-stash"), designs)
        assertEquals(null to emptySet<String>(), UserSync.meProgress("<html>", dg))
    }

    @Test fun stashModuleLevel() {
        assertEquals(12, Workshop.userModuleLevel("""{"data":[{"moduleId":"stash","currentLevel":12},{"moduleId":"workbench","currentLevel":3}]}""", "stash"))
        assertEquals(null, Workshop.userModuleLevel("""{"data":[]}""", "stash"))
    }
}
