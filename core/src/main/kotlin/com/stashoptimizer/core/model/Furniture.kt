package com.stashoptimizer.core.model

import kotlinx.serialization.Serializable

/** What a piece of outpost furniture accepts. */
@Serializable
enum class Accepts(val label: String) {
    TRINKETS("trinkets"),
    WEAPONS("weapons"),
    RECYCLABLES("recyclables"),
    SCRAPPY_FOOD("Scrappy's food");
}

/**
 * A kind of outpost furniture (the editable catalogue). Each slot holds one stack.
 */
@Serializable
data class FurnitureType(
    val key: String,
    val name: String,
    val slots: Int,
    val accepts: Set<Accepts>,
) {
    fun accepts(item: Item?): Boolean {
        if (item == null) return false
        return (Accepts.TRINKETS in accepts && item.type == ItemTypes.TRINKET) ||
            (Accepts.WEAPONS in accepts && item.type in ItemTypes.WEAPONS) ||
            (Accepts.RECYCLABLES in accepts && item.type == ItemTypes.RECYCLABLE) ||
            (Accepts.SCRAPPY_FOOD in accepts && item.id in ItemTypes.SCRAPPY_FOOD)
    }

    fun acceptsLabel(): String = accepts.sortedBy { it.ordinal }.joinToString(", ") { it.label }

    companion object {
        private val T = setOf(Accepts.TRINKETS)
        private val W = setOf(Accepts.WEAPONS)

        /** The 15 pieces from the prototype's FURN list, in its order. */
        val DEFAULTS: List<FurnitureType> = listOf(
            FurnitureType("sturdy_shelf", "Sturdy Shelf", 24, T),
            FurnitureType("diner_cupboard", "Diner Cupboard", 16, setOf(Accepts.TRINKETS, Accepts.RECYCLABLES, Accepts.SCRAPPY_FOOD)),
            FurnitureType("chambers_shelf", "Chambers Shelf", 12, T),
            FurnitureType("cafeteria_table", "Cafeteria Table", 10, T),
            FurnitureType("ornate_den_shelf", "Ornate Den Shelf", 7, T),
            FurnitureType("polished_den_shelf", "Polished Den Shelf", 6, T),
            FurnitureType("warehouse_dresser", "Warehouse Dresser", 5, T),
            FurnitureType("sturdy_weapon_rack", "Sturdy Weapon Rack", 4, W),
            FurnitureType("polished_weapon_rack", "Polished Weapon Rack", 4, W),
            FurnitureType("battered_weapon_rack", "Battered Weapon Rack", 3, W),
            FurnitureType("clinic_medical_cabinet", "Clinic Medical Cabinet", 3, T),
            FurnitureType("diner_sofa", "Diner Sofa", 3, T),
            FurnitureType("sturdy_den_shelf", "Sturdy Den Shelf", 3, T),
            FurnitureType("battered_den_shelf", "Battered Den Shelf", 2, T),
            FurnitureType("battered_stash", "Battered Stash", 1, T),
        )
    }
}

/** A piece of furniture you own: an instance of a [FurnitureType]. */
@Serializable
data class OwnedFurniture(val id: Long, val typeKey: String)
