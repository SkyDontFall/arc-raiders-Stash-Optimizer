package com.stashoptimizer.ui.screens.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashoptimizer.core.model.OwnedFurniture
import com.stashoptimizer.core.model.StateOps
import com.stashoptimizer.core.paste.ItemMatcher
import com.stashoptimizer.data.plan.PlanEngine
import com.stashoptimizer.data.plan.PlanSnapshot
import com.stashoptimizer.data.prefs.AppPrefs
import com.stashoptimizer.data.prefs.AppSettings
import com.stashoptimizer.data.state.StateRepository
import com.stashoptimizer.ui.common.UiMessages
import com.stashoptimizer.ui.common.fmt
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlanViewModel @Inject constructor(
    engine: PlanEngine,
    prefs: AppPrefs,
    private val state: StateRepository,
    private val messages: UiMessages,
) : ViewModel() {
    val snapshot: StateFlow<PlanSnapshot?> = engine.snapshot
    val settings: StateFlow<AppSettings> = prefs.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private fun change(label: String, message: String = label, transform: (com.stashoptimizer.core.model.UserState) -> com.stashoptimizer.core.model.UserState) =
        viewModelScope.launch { if (state.update(label, transform = transform)) messages.show(message, undoable = true) }

    fun didCraft(s: PlanSnapshot) = change("Crafted", "Stash updated with your crafts") { StateOps.applyCrafts(it, s.plan) }
    fun didMove(s: PlanSnapshot) = change("Moved to outpost", "Moved to your outpost") { StateOps.applyMoves(it, s.plan) }
    fun sold(s: PlanSnapshot, id: String, qty: Int) = change("Sold ${s.name(id)}", "Sold ${fmt(qty)} ${s.name(id)}") { StateOps.sold(it, id, qty) }
    fun recycled(s: PlanSnapshot, id: String, qty: Int) {
        val item = s.itemsById[id] ?: return
        change("Recycled ${item.name}", "Recycled ${fmt(qty)} ${item.name}") { StateOps.recycled(it, item, qty) }
    }
    fun never(s: PlanSnapshot, id: String) = change("Never suggest ${s.name(id)}", "${s.name(id)} won't be suggested. Change it in Storage.") { StateOps.never(it, id, true) }
    fun keepAll(s: PlanSnapshot, id: String) = change("Always keep ${s.name(id)}", "Keeping all your ${s.name(id)}. Change it in Stash.") { StateOps.keepAll(it, id) }

    fun loadExample() = change("Example stash", "Example stash loaded. Replace it with yours any time.") { st ->
        // The prototype wrote community ids (metal_parts); match them to the game data's (metal-parts).
        val items = snapshot.value?.catalog?.items.orEmpty()
        val matcher = ItemMatcher(items)
        val inventory = LinkedHashMap<String, Int>()
        for ((id, q) in EXAMPLE) {
            val c = if (items.isEmpty()) id else matcher.matchId(id) ?: id
            inventory[c] = (inventory[c] ?: 0) + q
        }
        st.copy(
            inventory = inventory,
            capacity = 88,
            furniture = st.furniture.ifEmpty {
                listOf("sturdy_shelf", "diner_cupboard", "battered_weapon_rack").mapIndexed { i, k -> OwnedFurniture(System.currentTimeMillis() + i, k) }
            },
        )
    }

    companion object {
        /** The prototype's example stash, in the community's ids. */
        val EXAMPLE = mapOf(
            "metal_parts" to 187, "plastic_parts" to 94, "rubber_parts" to 112, "fabric" to 73, "chemicals" to 88, "wires" to 41,
            "electrical_components" to 24, "mechanical_components" to 19, "steel_spring" to 21, "duct_tape" to 17, "arc_alloy" to 23,
            "oil" to 19, "simple_gun_parts" to 16, "arc_powercell" to 9, "battery" to 18, "durable_cloth" to 16, "bandage" to 12,
            "herbal_bandage" to 6, "shield_recharger" to 9, "light_ammo" to 320, "medium_ammo" to 185, "heavy_ammo" to 90, "ferro_i" to 2,
            "kettle_i" to 2, "rattler_i" to 1, "light_shield" to 2, "rubber_duck" to 3, "alien_duck" to 1, "film_reel" to 2,
            "breathtaking_snow_globe" to 1, "rope" to 7, "lemon" to 16, "apricot" to 14, "broken_flashlight" to 5,
            "damaged_heat_sink" to 4, "dog_collar" to 2, "fried_motherboard" to 3, "rusted_tools" to 4, "cat_bed" to 2,
        )
    }
}
