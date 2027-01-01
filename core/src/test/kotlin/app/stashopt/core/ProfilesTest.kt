package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test

class ProfilesTest {
    @Test fun startsWithMainOnly() {
        val l = Profiles.clean(null)
        assertEquals(listOf(Profile("main", "Main")), l.profiles)
        assertFalse(l.many)
        assertEquals("state.json", Profiles.stateFile("main"))
        assertEquals("state-p2.json", Profiles.stateFile("p2"))
    }

    @Test fun addRenameRemove() {
        var l = ProfileList()
        val a = Profiles.add(l, "  Alt ") as Profiles.Change.Ok
        l = a.list
        assertEquals("p2", a.id); assertEquals("Alt", l.profiles[1].name); assertTrue(l.many)
        assertTrue(Profiles.add(l, "alt") is Profiles.Change.Bad)
        assertTrue(Profiles.add(l, "   ") is Profiles.Change.Bad)
        l = (Profiles.rename(l, "p2", "Second") as Profiles.Change.Ok).list
        assertEquals("Second", l.profiles[1].name)
        l = Profiles.switch(l, "p2")
        assertEquals("p2", l.active)
        l = (Profiles.remove(l, "p2") as Profiles.Change.Ok).list
        assertEquals("main", l.active)
        assertTrue(Profiles.remove(l, "main") is Profiles.Change.Bad)
    }

    @Test fun idsNeverRepeatAfterRemoval() {
        var l = ProfileList()
        l = (Profiles.add(l, "A") as Profiles.Change.Ok).list // p2
        l = (Profiles.add(l, "B") as Profiles.Change.Ok).list // p3
        l = (Profiles.remove(l, "p2") as Profiles.Change.Ok).list
        val c = Profiles.add(l, "C") as Profiles.Change.Ok
        assertEquals(c.list.profiles.size, c.list.profiles.map { it.id }.toSet().size)
    }

    @Test fun cleanDropsBadEntries() {
        val l = Profiles.clean(ProfileList(listOf(Profile("../x", "Bad"), Profile("p2", "Alt"), Profile("p2", "Dup")), "nope"))
        assertEquals(listOf(Profile("p2", "Alt")), l.profiles)
        assertEquals("p2", l.active)
    }

    @Test fun backupHoldsEveryProfile() {
        val txt = Backup.encodeAll(listOf(ProfileState("main", "Main", AppState(slots = 388)), ProfileState("p2", "Alt", AppState(slots = 100))), "p2", 7)
        val r = Backup.decode(txt, null) as Backup.Result.Ok
        assertEquals(2, r.profiles.size)
        assertEquals("p2", r.active)
        assertEquals(100, r.state.slots)
        assertEquals(388, r.profiles[0].state.slots)
    }

    /** Also one with the background sync switch, which was part of an account up to 2.4.3. */
    @Test fun oldBackupStillReads() {
        val v1 = """{"format":"stash-optimizer-backup","version":1,"savedAt":3,"state":{"slots":250,"bgSync":true,"bgUnmetered":true}}"""
        val r = Backup.decode(v1, null) as Backup.Result.Ok
        assertEquals(250, r.state.slots)
        assertTrue(r.profiles.isEmpty())
    }

    @Test fun restoreKeepsKeysOnlyOfTheSameAccounts() {
        val old = ProfileList(listOf(Profile("main", "Main"), Profile("p2", "Alt"), Profile("p3", "Third")))
        val new = ProfileList(listOf(Profile("main", "main"), Profile("p2", "Friend")))
        assertEquals(listOf("p2", "p3"), Profiles.keysToClear(old, new))
        assertEquals(emptyList<String>(), Profiles.keysToClear(old, old))
    }
}
