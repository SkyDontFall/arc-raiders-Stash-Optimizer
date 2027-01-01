package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test

class UndoHistoryTest {
    @Test fun undoAfterASyncKeepsTheSyncedStash() {
        val h = UndoHistory()
        val start = AppState(inv = mapOf("a" to 1))
        h.record(start)
        val edited = start.copy(inv = mapOf("a" to 5), keep = mapOf("a" to 2))
        val sync = { s: AppState -> s.copy(inv = mapOf("b" to 9), lastSync = 7) }
        h.applyToAll(sync)
        val back = h.undo(sync(edited))!!
        assertEquals(mapOf("b" to 9), back.inv); assertEquals(7L, back.lastSync)
        assertEquals(emptyMap<String, Int>(), back.keep)
        assertNull(h.undo(back))
    }

    @Test fun skipsCopiesThatChangeNothing() {
        val h = UndoHistory()
        h.record(AppState(inv = mapOf("a" to 1)))
        val synced = h.run { applyToAll { it.copy(inv = mapOf("b" to 1)) }; AppState(inv = mapOf("b" to 1)) }
        assertNull(h.undo(synced))
    }

    @Test fun keepsOnlyTheNewest() {
        val h = UndoHistory(max = 2)
        for (i in 1..3) h.record(AppState(slots = i))
        assertEquals(3, h.undo(AppState())!!.slots); assertEquals(2, h.undo(AppState())!!.slots); assertNull(h.undo(AppState()))
    }
}
