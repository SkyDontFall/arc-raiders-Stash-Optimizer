package app.stashopt.core

/**
 * Matches ids and names from ARC Tracker, the community data and pasted lists to the
 * MetaForge item list (the master list). Order: exact id, underscores to hyphens,
 * normalised name (plural-insensitive), then word overlap of at least 60%. [ALIASES] come before all of these.
 */
class Matcher(items: Collection<GameItem>) {
    private val ids = items.associateBy { it.id }
    private val byName = HashMap<String, String>()
    private val words: List<Pair<String, Set<String>>>

    init {
        // Prefer the plain item over variants with the same name (e.g. "wires" over "wires-recipe").
        for (it in items.sortedWith(compareBy({ it.id.length }, { it.id }))) {
            byName.putIfAbsent(key(it.n), it.id)
        }
        for (it in items.sortedWith(compareBy({ it.id.length }, { it.id }))) {
            byName.putIfAbsent(key(it.id.replace('-', ' ').replace('_', ' ')), it.id)
        }
        words = items.map { it.id to wordSet(it.n) }
    }

    /** The display name of a MetaForge id, or null. */
    fun nameOf(id: String?): String? = id?.let { ids[it]?.n }

    /**
     * Returns the MetaForge id, or null if nothing matches well enough. [byWords] false leaves out the
     * word overlap: an item the game data doesn't know stays unmatched instead of counting as another one.
     */
    fun match(id: String?, name: String?, manual: Map<String, String> = emptyMap(), byWords: Boolean = true): String? {
        val idKey = id?.trim()?.lowercase()
        if (!idKey.isNullOrEmpty()) {
            manual[manualKey(idKey)]?.let { if (it in ids) return it }
            ALIASES[idKey]?.let { if (it in ids) return it }
            if (idKey in ids) return idKey
            val hy = idKey.replace('_', '-')
            if (hy in ids) return hy
        }
        if (!name.isNullOrBlank()) manual[manualKey(name)]?.let { if (it in ids) return it }
        for (cand in listOfNotNull(name, idKey?.replace('_', ' ')?.replace('-', ' '))) {
            val k = key(cand)
            if (k.isEmpty()) continue
            byName[k]?.let { return it }
        }
        // ARC Tracker leaves the word out: its "Bulwark" is the Bulwark Stencil.
        for (cand in listOfNotNull(name, idKey?.replace('_', ' '))) byName[key("$cand stencil")]?.let { return it }
        if (!byWords) return null
        for (cand in listOfNotNull(name, idKey?.replace('_', ' ')?.replace('-', ' '))) {
            val w = wordSet(cand)
            if (w.isEmpty()) continue
            var best: String? = null
            var bestScore = 0.0
            for ((iid, iw) in words) {
                if (iw.isEmpty()) continue
                val common = w.intersect(iw).size
                val score = common.toDouble() / maxOf(w.size, iw.size)
                if (score > bestScore || (score == bestScore && best != null && iid.length < best.length)) { bestScore = score; best = iid }
            }
            if (bestScore >= 0.6) return best
        }
        return null
    }

    companion object {
        /** ARC Tracker ids whose MetaForge item has another name, or shares its name with other items. */
        private val ALIASES = mapOf(
            "aphelion" to "aphelion-rifle",
            "rascal_i" to "rascal",
            "football_shoes_green" to "colorful-shoes-rare",
            "football_shoes_red" to "colorful-shoes-epic",
            "football_shoes_silver" to "colorful-shoes",
            "study_armchair" to "study-armchair-res-armchair-01-a",
            "study_armchair_design" to "study-armchair-design-res-armchair-01-a",
        )

        fun norm(s: String): String = s.lowercase().replace("&", "and").replace(Regex("[^a-z0-9]+"), " ").trim()

        private fun singular(w: String): String = when {
            w.length > 4 && w.endsWith("ies") -> w.dropLast(3) + "y"
            w.length > 3 && w.endsWith("es") && (w.endsWith("ses") || w.endsWith("xes") || w.endsWith("ches") || w.endsWith("shes")) -> w.dropLast(2)
            w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
            else -> w
        }

        /** Lowercase letters and digits only, each word singular. */
        fun key(s: String): String = norm(s).split(' ').filter { it.isNotEmpty() }.joinToString("") { singular(it) }

        fun wordSet(s: String): Set<String> = norm(s).split(' ').filter { it.isNotEmpty() }.map { singular(it) }.toSet()

        fun manualKey(s: String): String = "k:" + key(s)
    }
}
