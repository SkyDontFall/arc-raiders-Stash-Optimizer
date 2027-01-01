package app.stashopt.core

/** Earlier states for Undo, newest last. */
class UndoHistory(private val max: Int = 40) {
    private val past = ArrayDeque<AppState>()

    fun record(before: AppState) { past.addLast(before); while (past.size > max) past.removeFirst() }

    /** Puts a change that isn't an undo step (a background sync) into every copy, so undo doesn't take it away. */
    fun applyToAll(fn: (AppState) -> AppState) { for (i in past.indices) past[i] = fn(past[i]) }

    /** The state to go back to, or null. Skips copies that [applyToAll] made the same as [now]. */
    fun undo(now: AppState): AppState? {
        while (true) { val s = past.removeLastOrNull() ?: return null; if (s != now) return s }
    }

    fun clear() = past.clear()
}
