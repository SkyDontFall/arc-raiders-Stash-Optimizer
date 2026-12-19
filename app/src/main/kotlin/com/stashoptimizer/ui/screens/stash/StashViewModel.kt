package com.stashoptimizer.ui.screens.stash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashoptimizer.core.model.Category
import com.stashoptimizer.core.model.Item
import com.stashoptimizer.core.model.ItemTypes
import com.stashoptimizer.core.model.Slots
import com.stashoptimizer.core.model.StateOps
import com.stashoptimizer.core.paste.ItemMatcher
import com.stashoptimizer.data.plan.PlanEngine
import com.stashoptimizer.data.plan.PlanSnapshot
import com.stashoptimizer.data.state.StateRepository
import com.stashoptimizer.ui.common.UiMessages
import com.stashoptimizer.ui.common.fmt
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class StashSort(val label: String) { SLOTS("Most slots first"), NAME("A to Z"), KIND("By kind") }

data class StashRow(val item: Item, val qty: Int, val slots: Int, val keep: Int, val reserved: Int)

data class StashUi(
    val snapshot: PlanSnapshot,
    val rows: List<StashRow>,
    val suggestions: List<Pair<Item, Int>>,
    val totalItems: Int,
)

@HiltViewModel
class StashViewModel @Inject constructor(
    engine: PlanEngine,
    private val state: StateRepository,
    private val messages: UiMessages,
) : ViewModel() {
    val addQuery = MutableStateFlow("")
    val filter = MutableStateFlow("")
    val sort = MutableStateFlow(StashSort.SLOTS)

    val ui: StateFlow<StashUi?> = combine(engine.snapshot.filterNotNull(), addQuery, filter, sort) { s, q, f, so -> build(s, q, f, so) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private fun build(s: PlanSnapshot, query: String, filter: String, sort: StashSort): StashUi {
        val f = ItemMatcher.norm(filter)
        val rows = s.state.inventory.mapNotNull { (id, q) ->
            val item = s.itemsById[id] ?: Item.placeholder(id, id, null)
            if (f.isNotEmpty() && !ItemMatcher.norm(item.name).contains(f)) return@mapNotNull null
            StashRow(item, q, Slots.of(item, q), s.state.keep[id] ?: 0, s.reserve[id] ?: 0)
        }.sortedWith(
            when (sort) {
                StashSort.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.item.name }
                StashSort.KIND -> compareBy<StashRow> { Category.ORDER.indexOf(it.item.category) }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.item.name }
                StashSort.SLOTS -> compareByDescending<StashRow> { it.slots }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.item.name }
            },
        )
        val q = ItemMatcher.norm(query)
        val suggestions = if (q.isEmpty()) emptyList() else s.items
            .filter { it.type != ItemTypes.BLUEPRINT || q.contains("blueprint") }
            .mapNotNull { item -> ItemMatcher.norm(item.name).indexOf(q).takeIf { it >= 0 }?.let { item to it } }
            .sortedWith(compareBy<Pair<Item, Int>> { it.second }.thenBy { it.first.name.length })
            .take(12)
            .map { (item, _) -> item to (s.state.inventory[item.id] ?: 0) }
        return StashUi(s, rows, suggestions, s.state.inventory.size)
    }

    private fun change(label: String, message: String, transform: (com.stashoptimizer.core.model.UserState) -> com.stashoptimizer.core.model.UserState) =
        viewModelScope.launch { if (state.update(label, transform = transform)) messages.show(message, undoable = true) }

    fun add(item: Item) {
        addQuery.value = ""
        change("Added ${item.name}", "${item.name} added") { StateOps.addQty(it, item.id, 1) }
    }

    fun step(item: Item, delta: Int) = viewModelScope.launch {
        var now = 0
        if (state.update("${item.name} ${if (delta > 0) "+" else "−"}") { s -> StateOps.addQty(s, item.id, delta).also { now = it.inventory[item.id] ?: 0 } }) {
            messages.show("${item.name}: ${fmt(now)}", undoable = true)
        }
    }

    fun setQty(item: Item, qty: Int) = change("${item.name} set to ${fmt(qty)}", "${item.name}: ${fmt(qty)}") { StateOps.setQty(it, item.id, qty) }

    fun setKeep(item: Item, qty: Int) = change(
        "Keep at least ${fmt(qty)} ${item.name}",
        if (qty > 0) "Keeping at least ${fmt(qty)} ${item.name}" else "No minimum for ${item.name}",
    ) { StateOps.setKeep(it, item.id, qty) }

    fun clearAll() = change("Emptied stash list", "Stash list emptied. Undo brings it back.") { it.copy(inventory = emptyMap()) }
}
