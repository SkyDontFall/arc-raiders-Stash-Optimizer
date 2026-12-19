package com.stashoptimizer.data.plan

import com.stashoptimizer.core.model.Goal
import com.stashoptimizer.core.model.Item
import com.stashoptimizer.core.model.UserState
import com.stashoptimizer.core.plan.GridCell
import com.stashoptimizer.core.plan.Optimizer
import com.stashoptimizer.core.plan.PlanInput
import com.stashoptimizer.core.plan.PlanResult
import com.stashoptimizer.core.plan.Reserve
import com.stashoptimizer.core.plan.StashGrid
import com.stashoptimizer.data.di.ApplicationScope
import com.stashoptimizer.data.gamedata.GameCatalog
import com.stashoptimizer.data.gamedata.GameDataRepository
import com.stashoptimizer.data.state.StateRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/** Everything the screens and the widget need, recomputed whenever your data or the game data changes. */
data class PlanSnapshot(
    val state: UserState,
    val catalog: GameCatalog,
    /** Game items plus placeholders for unknown stash items. */
    val items: List<Item>,
    val itemsById: Map<String, Item>,
    /** Goals you ticked and haven't marked done: their materials are kept. */
    val activeGoals: List<Goal>,
    val reserve: Map<String, Int>,
    val plan: PlanResult,
    val grid: List<GridCell>,
) {
    fun name(id: String): String = itemsById[id]?.name ?: id
    /** Stash items that game data doesn't know: shown with a warning. */
    val unknownInStash: List<String> get() = state.inventory.keys.filter { itemsById[it]?.placeholder != false }
}

/** Runs the optimizer off the main thread and shares the latest result app-wide. */
@Singleton
class PlanEngine @Inject constructor(
    gameData: GameDataRepository,
    state: StateRepository,
    @ApplicationScope scope: CoroutineScope,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    val snapshot: StateFlow<PlanSnapshot?> = combine(gameData.catalogFlow.filterNotNull(), state.stateFlow) { c, s -> c to s }
        .mapLatest { (c, s) -> compute(c, s) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, null)

    companion object {
        fun compute(catalog: GameCatalog, s: UserState): PlanSnapshot {
            val items = catalog.withExtras(s.extraItems)
            val byId = items.associateBy { it.id }
            val active = (s.goals - s.doneGoals).mapNotNull { catalog.goalsById[it] }
            val reserve = Reserve.compute(s.keep, active)
            val plan = Optimizer.plan(
                PlanInput(
                    items = items,
                    inventory = s.inventory,
                    reserve = reserve,
                    never = s.never,
                    includeGear = s.includeGear,
                    benchLevels = s.benchLevels,
                    furnitureTypes = s.furnitureTypes,
                    ownedFurniture = s.furniture,
                    stored = s.stored,
                    capacity = s.capacity,
                ),
            )
            val grid = StashGrid.cells(byId, s.inventory, plan.inventoryAfter, s.capacity)
            return PlanSnapshot(s, catalog, items, byId, active, reserve, plan, grid)
        }
    }
}
