package app.stashopt.core

import kotlinx.serialization.Serializable

/** One game item. Short field names keep the bundled snapshot small. */
@Serializable
data class GameItem(
    val id: String,
    val n: String,
    val t: String = "Misc",
    val r: String? = null,
    val v: Long = 0,
    val s: Int = 1,
    /** Recipe: input item id to quantity per craft. */
    val rc: Map<String, Int>? = null,
    /** Benches that can craft it (community bench ids). Empty = anywhere. */
    val b: List<String> = emptyList(),
    val bl: Int = 1,
    /** How many one craft makes. */
    val q: Int = 1,
    /** What recycling one gives. */
    val ry: Map<String, Int>? = null,
    /** Research Points one gives at the Research Station (research items only). */
    val rp: Int = 0,
    /** MetaForge loot area: where in a raid it turns up ("Exodus", "Commercial, Residential", "ARC"). */
    val la: String? = null,
)

@Serializable
data class Goal(
    val id: String,
    val g: String,
    val n: String,
    val req: Map<String, Int>,
    /** What has to happen before it can be built, e.g. "Needs 4 Outpost rooms". */
    val pre: String? = null,
    /** Steps that aren't items (ARC damage, a task). Shown, never planned for. */
    val x: List<String> = emptyList(),
    /** Workshop station id and level, for workshop upgrades. */
    val st: String? = null,
    val lv: Int = 0,
    /** Research Points needed (Research Station researches). */
    val rp: Int = 0,
    /** Research kind: blueprint, design or perk. Outpost furniture: its kind (shelves, stash, sofa...). */
    val k: String? = null,
    /** Outpost furniture: how it is obtained, letters S starter, P Outpost project, R researched design, F found. */
    val how: String? = null,
    /** Outpost furniture: the MetaForge item id of the piece (for its icon). */
    val item: String? = null,
)

/** A workshop station. Its upgrades are the goals whose st is this id. */
@Serializable
data class Station(val id: String, val n: String, val max: Int, val note: String? = null)

/** Item rarity as the game shows it. MetaForge labels Amplified weapons "Amplified"; in game they are Legendary. */
object Rarity {
    fun of(r: String?): String? = if (r.equals("Amplified", ignoreCase = true)) "Legendary" else r

    /** "Amplified Aphelion (Bigger Mag, Charged Burst)" -> ("Amplified Aphelion", "Bigger Mag · Charged Burst"). Other names unchanged. */
    fun splitPerks(name: String): Pair<String, String?> {
        val i = name.indexOf(" (")
        if (!name.startsWith("Amplified ") || i < 0 || !name.endsWith(")")) return name to null
        return name.substring(0, i) to name.substring(i + 2, name.length - 1).split(",").joinToString(" · ") { it.trim() }
    }
}

object Groups {
    const val WORKSHOP = "Workshop upgrades"
    const val OUTPOST = "Outpost rooms"
    const val PROJECTS = "Projects"
    const val QUESTS = "Quests"
    const val RESEARCH = "Research Station"
    const val FURNITURE = "Outpost furniture"
}

/**
 * The game level to show. ARC Tracker's profile says 1 for a level-75 player (live check 2026-12-21),
 * so 1 never counts as synced: a synced level above 1 wins, then the user's own, else none.
 */
object PlayerLevel {
    data class Shown(val level: Int, val fromSync: Boolean)
    fun shown(s: AppState): Shown? = when {
        s.playerLevel > 1 -> Shown(s.playerLevel, true)
        s.levelByHand > 0 -> Shown(s.levelByHand, false)
        else -> null
    }
    const val MAX = 999
}

/** What the user wants from a goal: one state, shown as one control. */
enum class GoalState { NONE, SAVING, DONE }

object GoalStates {
    fun of(s: AppState, id: String): GoalState = when (id) {
        in s.done -> GoalState.DONE
        in s.goals -> GoalState.SAVING
        else -> GoalState.NONE
    }

    /** Sets one goal's state. Done goals keep nothing, so they leave the saving set. */
    fun set(s: AppState, id: String, st: GoalState): AppState = when (st) {
        GoalState.NONE -> s.copy(goals = s.goals - id, done = s.done - id, syncedDone = s.syncedDone - id, wishOrder = s.wishOrder - id)
        // A new star goes to the bottom of the Wishlist; starring again keeps its place.
        GoalState.SAVING -> s.copy(goals = s.goals + id, done = s.done - id, syncedDone = s.syncedDone - id,
            wishOrder = if (id in s.goals) s.wishOrder else Wishlist.order(s).let { o -> if (id in o) o else o + id })
        GoalState.DONE -> s.copy(goals = s.goals - id, done = s.done + id, wishOrder = s.wishOrder - id)
    }

    /** Sets station levels: upgrades up to each level are done, later ones aren't (an Expedition can reset a station). */
    fun stationLevels(s: AppState, levels: Map<String, Int>, goals: List<Goal>): AppState {
        val (reached, above) = goals.filter { it.st in levels }.partition { it.lv <= levels.getValue(it.st!!) }
            .let { (r, a) -> r.map { it.id }.toSet() to a.map { it.id }.toSet() }
        return s.copy(bench = s.bench + levels, done = s.done - above + reached, goals = s.goals - reached, syncedDone = s.syncedDone - above)
    }

    /** Marks goals done from an ARC Tracker sync, with the sync badge. Never un-does anything. */
    fun syncDone(s: AppState, ids: Collection<String>): AppState =
        if (ids.isEmpty()) s else s.copy(goals = s.goals - ids.toSet(), done = s.done + ids, syncedDone = s.syncedDone + ids)
}

@Serializable
data class GameData(
    val items: List<GameItem>,
    val goals: List<Goal>,
    val benches: Map<String, String>,
    val metaforgeAt: Long = 0,
    val communitySha: String = "",
    val stations: List<Station> = emptyList(),
    /** When the workshop, project and research costs were published, and by whom. */
    val workshopAt: Long = 0,
    val workshopSource: String = "",
    /** Format version of this file. A saved file older than [CURRENT_VERSION] is not used. */
    val dv: Int = 0,
) {
    companion object {
        /** Raise this whenever the app starts needing data that older saved files don't have. */
        const val CURRENT_VERSION = 3
    }

    @kotlinx.serialization.Transient
    val byId: Map<String, GameItem> = items.associateBy { it.id }
    @kotlinx.serialization.Transient
    val goalById: Map<String, Goal> = goals.associateBy { it.id }
    @kotlinx.serialization.Transient
    private val blueprints: Set<String> = items.filter { it.t == "Blueprint" }.map { Matcher.norm(it.n) }.toSet()

    /**
     * True when [it] has a blueprint that isn't in [learned]. Until a sync reports learned blueprints
     * nothing counts as locked. A weapon's blueprint has no tier in its name: "Anvil Blueprint" makes "Anvil I".
     */
    fun blueprintMissing(it: GameItem, learned: Set<String>): Boolean = learned.isNotEmpty() && it.id !in learned &&
        (Matcher.norm(it.n + " blueprint") in blueprints || Matcher.norm(it.n.removeSuffix(" I") + " blueprint") in blueprints)
}

/** What a furniture piece accepts. */
enum class Accepts { TRINKETS, WEAPONS, RECYCLABLES, FOOD }

@Serializable
data class Furniture(
    val uid: String,
    val name: String,
    val slots: Int,
    val accepts: Set<Accepts>,
)

/** Everything the user owns and chose, saved on the phone and in backups (never keys). */
@Serializable
data class AppState(
    val inv: Map<String, Int> = emptyMap(),
    val out: Map<String, Int> = emptyMap(),
    val keep: Map<String, Int> = emptyMap(),
    val never: Set<String> = emptySet(),
    val goals: Set<String> = emptySet(),
    val done: Set<String> = emptySet(),
    val slots: Int = 160,
    val furn: List<Furniture> = emptyList(),
    val bench: Map<String, Int> = emptyMap(),
    val gear: Boolean = false,
    /** ARC Tracker / pasted id or name key -> MetaForge id, picked by hand. */
    val manualMatches: Map<String, String> = emptyMap(),
    val lastSync: Long = 0,
    /** Where [slots] came from: "arc" (an ARC Tracker sync), "you" (set by hand) or "" (never set). */
    val slotsFrom: String = "",
    /** When [slots] was last set. */
    val slotsAt: Long = 0,
    /** Stash expansion level (1 to 12) and Expeditions completed, as picked by hand. 0 level = not picked. */
    val stashLevel: Int = 0,
    val expeditions: Int = 0,
    /** Slots in use as ARC Tracker counted them at the last sync. 0 = unknown, or the stash changed since. */
    val arcUsed: Int = 0,
    /** Stash Expansions bought from Ermal, as picked by hand (+12 slots each). */
    val ermal: Int = 0,
    /** Goals ARC Tracker reported as done (shown with a sync badge). */
    val syncedDone: Set<String> = emptySet(),
    /** Outpost furniture goal ids (f_...) the user owns. */
    val owned: Set<String> = emptySet(),
    /** From ARC Tracker's profile: player name and level, when known. */
    val player: String = "",
    val playerLevel: Int = 0,
    /** Blueprints ARC Tracker says are learned: MetaForge ids of the blueprints and of the items they make. */
    val learned: Set<String> = emptySet(),
    /** Blueprints, designs and stencils the user marked as learned (item ids). ARC Tracker shares no designs or stencils. */
    val learnedByHand: Set<String> = emptySet(),
    /** Stacks in overflow at the last ARC Tracker sync (0 = none or unknown). */
    val arcOverflow: Int = 0,
    /** How many of those stacks couldn't be matched to an item. */
    val overflowUnmatched: Int = 0,
    /**
     * Items in the game's stash overflow at the last ARC Tracker sync (MetaForge id to count), apart from [inv].
     * Read-only and not usable yet: never stash or suggestions, but their stacks count on top of the used slots; plans count them only as waiting (see [Overflow]).
     */
    val overflow: Map<String, Int> = emptyMap(),
    /** The loadout at the last ARC Tracker sync: section (equipment, backpack...) to item id and count. */
    val loadout: Map<String, Map<String, Int>> = emptyMap(),
    /** Outpost furniture goal ids (f_...) to how many the user owns, when more than one. */
    val ownedQty: Map<String, Int> = emptyMap(),
    /** Loadout weapon item id to its attachments (item id to count), from the last sync. */
    val loadoutMods: Map<String, Map<String, Int>> = emptyMap(),
    /** Furniture counts the last Outpost sync read (f_ id to count); a hand edit wins until these change. */
    val furnSynced: Map<String, Int> = emptyMap(),
    /** Share code of the user's public Outpost on arctracker.io, when they pasted one (route B). */
    val outpostCode: String = "",
    /** Where the Outpost last synced from: "me" (private, /api/me/outpost), "code" (public share) or "". */
    val outpostFrom: String = "",
    val outpostStats: OutpostStats? = null,
    /** Station levels the last hideout sync read; a level that still matches shows as "from ARC Tracker". */
    val benchSynced: Map<String, Int> = emptyMap(),
    /** The Stash module's level from the last hideout sync (0 = unknown). */
    val arcStashLevel: Int = 0,
    /** Quests in progress: goal id to [objectives done, objectives total], from the last sync. */
    val questProgress: Map<String, List<Int>> = emptyMap(),
    /** Game level typed in by the user (0 = not set). ARC Tracker's API has no real game level (live check, 2.3). */
    val levelByHand: Int = 0,
    /** Wishlist order, top = first served: goal ids and item wishes ("i:<item id>"). Starred goals not in it go last. */
    val wishOrder: List<String> = emptyList(),
    /** Item wishes: item id to how many the user wants. */
    val itemWishes: Map<String, Int> = emptyMap(),
    /** Wishes marked done, key to when, shown in a Done group for 7 days. */
    val wishDone: Map<String, Long> = emptyMap(),
)

enum class Kind(val label: String) {
    MAT("Materials"), RES("Research items"), USE("Ammo and consumables"), GEAR("Weapons and gear"), TRIN("Trinkets"), OTH("Keys and other")
}

/**
 * Stash groups, in the order the game sorts its stash by type. Each is one or more of the item
 * types the game prints on item cards (MetaForge's item_type uses the same names).
 */
enum class StashCategory(val label: String, val types: Set<String>) {
    WEAPONS("Weapons", setOf("Weapon")),
    MODS("Mods", setOf("Modification")),
    AUGMENTS("Augments and shields", setOf("Augment", "Shield")),
    AMMO("Ammo", setOf("Ammunition")),
    QUICK_USE("Quick use", setOf("Quick Use")),
    KEYS("Keys", setOf("Key")),
    MATERIALS("Materials", setOf("Basic Material", "Topside Material", "Refined Material", "Material", "Misc")),
    NATURE("Nature", setOf("Nature")),
    RECYCLABLES("Recyclables", setOf("Recyclable")),
    RESEARCH("Research items", setOf("Research Item")),
    TRINKETS("Trinkets", setOf("Trinket")),
    OTHER("Other", emptySet());

    companion object {
        private val byType = entries.flatMap { c -> c.types.map { it to c } }.toMap()
        fun of(it: GameItem?): StashCategory = it?.let { byType[it.t] } ?: OTHER
        /** Materials sort by tier inside their group: basic, topside, refined. */
        fun tier(it: GameItem?): Int = when (it?.t) { "Basic Material" -> 0; "Topside Material" -> 1; "Refined Material" -> 2; else -> 3 }
    }
}

object Types {
    val MATS = setOf("Basic Material", "Topside Material", "Refined Material", "Recyclable", "Nature", "Misc", "Material")
    val USE = setOf("Quick Use", "Ammunition")
    val GEAR = setOf("Weapon", "Augment", "Shield", "Modification")
    val CRAFTABLE = setOf("Basic Material", "Topside Material", "Refined Material", "Quick Use", "Ammunition", "Nature", "Misc", "Material")
    /** Not stash items: never listed. */
    val HIDDEN = setOf("Cosmetic", "Outfits", "Research")
    const val RESEARCH_ITEM = "Research Item"
    /** "Bench" of a recipe that only works during a raid: shown, never planned. */
    const val IN_RAID = "in_raid"
    /** Learned once, which uses the item up. A later copy can only be sold. */
    val LEARNABLE = setOf("Blueprint", "Design", "Stencil")

    /** True when another copy of [it] is of no use. A researched goal doesn't count: research gives the item, still to be learned. */
    fun learned(s: AppState, it: GameItem): Boolean = it.t in LEARNABLE && (it.id in s.learned || it.id in s.learnedByHand)

    /** Stencil Parts that painting one weapon takes, by the stencil's rarity (three player guides agree, 2027-01-02). */
    val STENCIL_COST = linkedMapOf("Uncommon" to 2, "Rare" to 4, "Epic" to 7, "Legendary" to 15)
    val FOOD_NAMES = setOf("apricot", "lemon", "prickly pear", "agave", "roots")

    fun kind(it: GameItem?): Kind = when {
        it == null -> Kind.OTH
        it.t == RESEARCH_ITEM -> Kind.RES
        it.t in MATS -> Kind.MAT
        it.t in USE -> Kind.USE
        it.t in GEAR -> Kind.GEAR
        it.t == "Trinket" -> Kind.TRIN
        else -> Kind.OTH
    }

    fun isFood(it: GameItem) = Matcher.norm(it.n) in FOOD_NAMES

    // The game decides item by item what furniture takes (a Queen Reactor fits nowhere), so type alone is not enough.
    // Lists from https://raider-tools.app/outpost/storage/. Every weapon fits a rack.
    // shortcut: bundled lists, update by hand when a game patch adds decoration items.
    private val DECORATION = (
        "agave air-freshener alarm-clock alien-duck apricot arcade-duck archive-desk-lamp bent-clothes-hanger " +
        "bicycle-pump bloated-tuna-can blown-fuses breathtaking-snow-globe broken-flashlight " +
        "broken-handheld-radio broken-taser bronze-statuette bureau-desk-lamp burnt-out-candles candle-holder " +
        "cat-bed coffee-pot colorful-shoes colorful-shoes-epic colorful-shoes-rare " +
        "crumpled-plastic-bottle dart-board dead-flowers deflated-football desk-lamp diving-googles " +
        "dog-collar doodly-duck elephant-obelisk empty-wine-bottle equatorial-sundial expired-pasta " +
        "expired-respirator faded-photograph familiar-duck fancy-plate film-reel fine-wristwatch flashy-duck " +
        "food-wrapper frosty-duck frying-pan garlic-press gentle-duck glitched-arc-circuitry " +
        "glitched-arc-light-ring glitched-arc-phased-array glitched-arc-power-converter " +
        "glitched-arc-transmitter harmonica headphones household-cleaner humidifier husk-lily " +
        "ice-cream-scooper lances-mixtape-5th-edition lemon leviathans-crown-ship-model light-bulb " +
        "mask-fragment mri-duck music-album music-box number-plate painted-box plastic-trash playing-cards " +
        "portable-television poster-natural-wonder potted-plant pottery power-bank power-cable prickly-pear " +
        "project-pathos-empathy-core projector purification-system-blueprint radio railway-lantern recorder " +
        "red-coral-jewelry remote-control ripped-safety-vest rock-salt roots rosary rubber-bands rubber-duck " +
        "ruined-accordion ruined-handcuffs ruined-parachute ruined-riot-shield sextant silver-teaspoon-set " +
        "sirena-dorata-ship-model spring-cushion statuette tattered-clothes tellurion toaster torn-book " +
        "train-model tropical-duck twilight-compass-ship-model vase velocity-ship-model " +
        "very-comfortable-pillow vintage-steering-wheel volcanic-rock wind-sprite-ship-model"
        ).split(' ').toSet()
    private val PILLOWS = (
        "spring-cushion very-comfortable-pillow"
        ).split(' ').toSet()

    fun accepts(f: Furniture, it: GameItem?): Boolean {
        if (it == null) return false
        val fits = if (f.uid.startsWith("diner_sofa")) PILLOWS else DECORATION
        if (it.t != "Weapon" && it.id !in fits) return false
        return (Accepts.TRINKETS in f.accepts && it.t == "Trinket") ||
            (Accepts.WEAPONS in f.accepts && it.t == "Weapon") ||
            (Accepts.RECYCLABLES in f.accepts && it.t == "Recyclable") ||
            (Accepts.FOOD in f.accepts && isFood(it))
    }
}

/** The 15 outpost furniture pieces from the prototype, used to seed the editable list. */
object FurnitureCatalog {
    private val T = setOf(Accepts.TRINKETS)
    private val W = setOf(Accepts.WEAPONS)
    val pieces: List<Furniture> = listOf(
        Furniture("sturdy_shelf", "Sturdy Shelf", 24, T),
        Furniture("diner_cupboard", "Diner Cupboard", 16, setOf(Accepts.TRINKETS, Accepts.RECYCLABLES, Accepts.FOOD)),
        Furniture("chambers_shelf", "Chambers Shelf", 12, T),
        Furniture("cafeteria_table", "Cafeteria Table", 10, T),
        Furniture("ornate_den_shelf", "Ornate Den Shelf", 7, T),
        Furniture("polished_den_shelf", "Polished Den Shelf", 6, T),
        Furniture("warehouse_dresser", "Warehouse Dresser", 5, T),
        Furniture("sturdy_weapon_rack", "Sturdy Weapon Rack", 4, W),
        Furniture("polished_weapon_rack", "Polished Weapon Rack", 4, W),
        Furniture("battered_weapon_rack", "Battered Weapon Rack", 3, W),
        Furniture("clinic_medical_cabinet", "Clinic Medical Cabinet", 3, T),
        Furniture("diner_sofa", "Diner Sofa", 3, T),
        Furniture("sturdy_den_shelf", "Sturdy Den Shelf", 3, T),
        Furniture("battered_den_shelf", "Battered Den Shelf", 2, T),
        Furniture("battered_stash", "Battered Stash", 1, T),
    )
}
