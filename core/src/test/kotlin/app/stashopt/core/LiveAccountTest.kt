package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * R's live account through ARC Tracker's public API with R's own keys (2026-12-21 11:40 UTC, game
 * read 00:37 UTC): every user endpoint the app syncs from, run through the same parsers the app uses.
 * Fixtures: core/src/test/resources/live-2026-12-21 (user id removed).
 */
class LiveAccountTest {
    private val d = GameDataBuilder.decode(File("../app/src/main/assets/gamedata.json").readText())
    private val m = Matcher(d.items)
    private fun r(n: String) = javaClass.getResource("/live-2026-12-21/$n.json")!!.readText()

    @Test fun stashAllPagesMatch() {
        val pages = (1..8).map { ArcTrackerParser.parse(r("stash-$it"), it, 50) }
        assertTrue(pages.dropLast(1).all { it.hasMore }); assertFalse(pages.last().hasMore)
        val entries = pages.flatMap { it.entries }
        assertEquals(372, entries.size + pages.sumOf { it.skippedResearch })
        val unmatched = entries.filter { m.match(it.id, it.name, byWords = false) == null }.map { it.name ?: it.id }
        println("STASH stacks=${entries.size} research=${pages.sumOf { it.skippedResearch }} capacity=${pages.first().capacity} used=${pages.first().used} unmatched=$unmatched")
        // ARC Tracker sends data.slots {used: 372, max: 388} (read since 2.3).
        assertEquals(388, pages.first().capacity)
        assertEquals(372, pages.first().used)
        // data.overflow is a list, not a count: here 15 researched weapon perks (Magazine Geometry 101...).
        // Since 2.3 they mark their perk goals researched and leave no real overflow.
        assertNull(pages.first().overflow)
        val (perks, real) = ArcTrackerParser.splitOverflow(pages.first().overflowEntries!!, d)
        println("OVERFLOW perks=${perks.size} real=${real.size}")
        assertEquals(15, perks.size)
        assertEquals(0, real.size)
        assertEquals(emptyList<String>(), unmatched)
    }

    @Test fun workshopLevels() {
        val lv = Workshop.parseUserHideout(r("hideout"), d.stations)!!
        println("HIDEOUT $lv stash=${Workshop.userModuleLevel(r("hideout"), "stash")}")
        for (st in listOf("equipment_bench", "explosives_bench", "med_station", "refiner", "utility_bench")) assertEquals(st, 3, lv[st])
        assertEquals(4, lv["weapon_bench"]); assertEquals(4, lv["research_station"]); assertEquals(5, lv["scrappy"])
        assertEquals(12, Workshop.userModuleLevel(r("hideout"), "stash"))
    }

    @Test fun questsProjectsBlueprints() {
        val qDone = UserSync.doneQuests(r("quests_filter_completed"), d.goals, assumeDone = true)
        val pDone = UserSync.doneProjectPhases(r("projects"), d.goals)
        val (learned, bpGoals) = UserSync.learnedBlueprints(r("blueprints_learned"), d, m, assumeLearned = true)
        val prog = UserSync.questProgress(r("quests_filter_incomplete"), d.goals)
        println("QUESTS done goals=${qDone.size} $qDone")
        println("PROJECTS done phases=${pDone.size}")
        println("BLUEPRINTS learned items=${learned.size} goals=${bpGoals.size}")
        println("QUEST PROGRESS $prog")
        // This account has learned 90 of the 91 blueprints, all but Banjo: only that recipe may count as locked.
        assertEquals(listOf("Banjo"), d.items.filter { !it.rc.isNullOrEmpty() && d.blueprintMissing(it, learned) }.map { it.n })
        // 90 learned; weapons match their tier I item since 2.3 (Anvil -> Anvil I).
        assertTrue("anvil-i" in learned && "il-toro-i" in learned && "aphelion-rifle" in learned)
        val (bps, made) = learned.partition { d.byId[it]?.t == "Blueprint" }
        assertEquals(90, made.size)
        assertEquals(90, bps.size)
        assertEquals(10, qDone.size)
        // The incomplete-quests endpoint lists quests with completed:false only, no objective counts.
        assertTrue(prog.isEmpty())
    }

    @Test fun loadoutAndProfile() {
        val lo = UserSync.loadout(r("loadout"), m) { id -> d.byId[id]?.t }
        println("LOADOUT ${lo.sections} mods=${lo.mods}")
        val (name, level) = UserSync.profile(r("profile"))
        println("PROFILE name=$name level=$level")
        assertEquals("TestRaider", name)
        // ARC Tracker says playerLevel 1 for a level-75 player: not trusted since 2.3.
        assertNull(level)
        val st = AppState(playerLevel = level ?: 0)
        assertNull(PlayerLevel.shown(st))
        assertEquals(PlayerLevel.Shown(75, false), PlayerLevel.shown(st.copy(levelByHand = 75)))
        assertEquals(PlayerLevel.Shown(80, true), PlayerLevel.shown(st.copy(playerLevel = 80, levelByHand = 75)))
        assertTrue(lo.sections.values.sumOf { it.size } >= 10)
    }
}
