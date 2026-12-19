package com.stashoptimizer.core.model

/**
 * One item from the game data.
 *
 * @property recipe input item id to quantity for one craft; empty when the item can't be crafted.
 * @property benches workshop benches that can craft it (any one is enough); empty = no bench needed.
 * @property benchLevel bench level needed to craft it.
 * @property craftQuantity how many one craft makes.
 * @property recyclesInto what recycling one of it gives back.
 * @property placeholder true when the item came from the stash but is missing from game data.
 */
data class Item(
    val id: String,
    val name: String,
    val type: String,
    val rarity: String? = null,
    val value: Int = 0,
    val stackSize: Int = 1,
    val recipe: Map<String, Int> = emptyMap(),
    val benches: List<String> = emptyList(),
    val benchLevel: Int = 1,
    val craftQuantity: Int = 1,
    val recyclesInto: Map<String, Int> = emptyMap(),
    val questItem: Boolean = false,
    val placeholder: Boolean = false,
) {
    val hasRecipe: Boolean get() = recipe.isNotEmpty()
    val category: Category get() = Category.of(this)

    companion object {
        /** Stand-in for an item in the stash that game data doesn't know yet. */
        fun placeholder(id: String, name: String?, type: String?, value: Int = 0, stackSize: Int = 1) = Item(
            id = id,
            name = name?.takeIf { it.isNotBlank() } ?: id,
            type = type?.takeIf { it.isNotBlank() } ?: "Misc",
            value = value,
            stackSize = stackSize.coerceAtLeast(1),
            placeholder = true,
        )
    }
}

/**
 * Item types, as the game data names them. MetaForge calls every weapon "Weapon"; the prototype's data (still used
 * by the tests) names the weapon class, so both are listed.
 */
object ItemTypes {
    val WEAPONS = setOf(
        "Weapon", "Assault Rifle", "SMG", "Pistol", "Shotgun", "Battle Rifle", "Sniper Rifle", "LMG", "Hand Cannon", "Special",
    )
    val MATERIALS = setOf("Basic Material", "Topside Material", "Refined Material", "Material", "Recyclable", "Nature", "Misc")
    /** Types the optimizer may suggest crafting without the "weapons and gear" switch. */
    val CRAFTABLE = setOf(
        "Basic Material", "Topside Material", "Refined Material", "Material", "Quick Use", "Ammunition", "Nature", "Misc",
    )
    val GEAR_EXTRA = setOf("Augment", "Shield", "Modification")
    const val TRINKET = "Trinket"
    const val RECYCLABLE = "Recyclable"
    const val RESEARCH = "Research"
    const val BLUEPRINT = "Blueprint"

    /** Scrappy's food: the Diner Cupboard takes these. MetaForge ids, plus the prototype's for the tests. */
    val SCRAPPY_FOOD = setOf("apricot", "lemon", "prickly-pear", "agave", "roots", "prickly_pear")
}

/** The five colour groups used on the stash grid and lists. */
enum class Category(val label: String) {
    MATERIALS("Materials"),
    USE("Ammo and consumables"),
    GEAR("Weapons and gear"),
    TRINKETS("Trinkets"),
    OTHER("Keys and other");

    companion object {
        /** Display order on the grid and in "by kind" sorting. */
        val ORDER = listOf(MATERIALS, USE, GEAR, TRINKETS, OTHER)

        fun of(item: Item?): Category = when {
            item == null -> OTHER
            item.type in ItemTypes.MATERIALS -> MATERIALS
            item.type == "Quick Use" || item.type == "Ammunition" -> USE
            item.type in ItemTypes.WEAPONS || item.type in ItemTypes.GEAR_EXTRA -> GEAR
            item.type == ItemTypes.TRINKET -> TRINKETS
            else -> OTHER
        }
    }
}
