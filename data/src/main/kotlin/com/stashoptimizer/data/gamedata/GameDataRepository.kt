package com.stashoptimizer.data.gamedata

import android.content.Context
import androidx.room.withTransaction
import com.stashoptimizer.core.gamedata.GameData
import com.stashoptimizer.core.gamedata.GameDataBuilder
import com.stashoptimizer.core.gamedata.GameDataSources
import com.stashoptimizer.core.gamedata.ItemDto
import com.stashoptimizer.core.gamedata.LevelDto
import com.stashoptimizer.core.gamedata.ModuleDto
import com.stashoptimizer.core.gamedata.PhaseDto
import com.stashoptimizer.core.gamedata.ProjectDto
import com.stashoptimizer.core.gamedata.QuestDto
import com.stashoptimizer.core.model.IdMigration
import com.stashoptimizer.data.db.BenchNameEntity
import com.stashoptimizer.data.db.GameDataMetaEntity
import com.stashoptimizer.data.db.ItemEntity
import com.stashoptimizer.data.db.ProjectEntity
import com.stashoptimizer.data.db.ProjectPhaseCostEntity
import com.stashoptimizer.data.db.ProjectPhaseEntity
import com.stashoptimizer.data.db.QuestEntity
import com.stashoptimizer.data.db.QuestItemEntity
import com.stashoptimizer.data.db.StashDatabase
import com.stashoptimizer.data.db.WorkshopLevelCostEntity
import com.stashoptimizer.data.db.WorkshopModuleEntity
import com.stashoptimizer.data.prefs.AppPrefs
import com.stashoptimizer.data.state.StateRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton

sealed class RefreshResult {
    data class Updated(val items: Int, val quests: Int) : RefreshResult()
    data object AlreadyCurrent : RefreshResult()
    data class Failed(val message: String) : RefreshResult()
}

/**
 * Game data. MetaForge supplies items, recipes, recycling and quests; the community repository on GitHub supplies
 * workshop and project costs. A snapshot of both ships in assets/gamedata-sources.json, imported on first launch so
 * the app works offline at once; the Refresh button and a weekly job download fresh copies.
 */
@Singleton
class GameDataRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: StashDatabase,
    private val metaForge: MetaForgeClient,
    private val community: CommunityGameData,
    private val state: StateRepository,
    private val prefs: AppPrefs,
) {
    private val dao = db.gameData()
    private val mutex = Mutex()
    private val _catalog = MutableStateFlow<GameCatalog?>(null)
    val catalogFlow: StateFlow<GameCatalog?> = _catalog.asStateFlow()

    private val _progress = MutableStateFlow<String?>(null)
    /** What a running refresh is doing, for the Settings screen. Null when idle. */
    val progress: StateFlow<String?> = _progress.asStateFlow()

    suspend fun catalog(): GameCatalog = _catalog.value ?: run { ensureLoaded(); _catalog.filterNotNull().first() }

    /**
     * Loads game data into memory. Imports the bundled copy when the database has none, or still holds game data
     * from before MetaForge (whose item ids differ); saved data is then moved over to the new ids.
     */
    suspend fun ensureLoaded() {
        val imported = mutex.withLock {
            if (_catalog.value != null) return@withLock false
            val meta = dao.meta()
            if (meta == null || meta.source != GameDataBuilder.SOURCE) {
                save(readBundled(), fromBundle = true)
                true
            } else {
                _catalog.value = loadFromDb(meta)
                false
            }
        }
        if (imported) remapUserIds()
    }

    private suspend fun readBundled(): GameData = withContext(Dispatchers.Default) {
        val text = withContext(Dispatchers.IO) { context.assets.open(BUNDLED).bufferedReader().use { it.readText() } }
        GameDataBuilder.build(GameDataSources.parseBundle(text)).data
    }

    /** Downloads fresh game data from MetaForge and the community repository. */
    suspend fun refresh(): RefreshResult {
        val result = mutex.withLock { download() }
        if (result is RefreshResult.Updated) remapUserIds()
        return result
    }

    private suspend fun download(): RefreshResult = try {
        _progress.value = "Downloading items from MetaForge…"
        val items = metaForge.items { done, total -> _progress.value = "Downloading items from MetaForge: $done of ${total ?: "?"}" }
        _progress.value = "Downloading quests from MetaForge…"
        val quests = metaForge.quests()
        _progress.value = "Downloading workshop and project costs…"
        val workshop = community.download()
        val built = withContext(Dispatchers.Default) {
            GameDataBuilder.build(GameDataSources(items, quests, workshop.hideout, workshop.projects, java.time.LocalDate.now().toString()))
        }
        val d = built.data
        val now = System.currentTimeMillis()
        when {
            d.items.size < MIN_ITEMS || d.modules.isEmpty() ->
                RefreshResult.Failed("The downloaded game data looks incomplete, so the current data was kept.")
            _catalog.value?.let { it.sameData(d) } == true -> {
                prefs.setGameDataChecked(now)
                RefreshResult.AlreadyCurrent
            }
            else -> {
                save(d, fromBundle = false)
                prefs.setGameDataChecked(now)
                RefreshResult.Updated(d.items.size, d.quests.size)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: UnknownHostException) {
        RefreshResult.Failed("No internet connection. The game data you have keeps working.")
    } catch (e: MetaForgeClient.MetaForgeException) {
        RefreshResult.Failed(e.message)
    } catch (e: CommunityGameData.HttpStatusException) {
        RefreshResult.Failed(
            if (e.code == 403 || e.code == 429) "GitHub is limiting downloads of the workshop costs right now. Try again in an hour."
            else "GitHub had a problem with the workshop costs (error ${e.code}). Try again later.",
        )
    } catch (e: IOException) {
        RefreshResult.Failed("The download didn't finish. Check your connection and try again.")
    } catch (e: Exception) {
        RefreshResult.Failed("The new game data couldn't be read, so the current data was kept.")
    } finally {
        _progress.value = null
    }

    /**
     * Moves saved amounts, choices and ticked goals onto the current game data's ids. Used after importing or
     * refreshing game data, and after restoring a backup made with older game data.
     */
    suspend fun remapUserIds() {
        val c = catalog()
        state.update("Matched saved items to the game data", undoable = false) { IdMigration.remap(it, c.items, c.goalsById.keys) }
    }

    private suspend fun save(d: GameData, fromBundle: Boolean) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            dao.clearItems(); dao.clearModules(); dao.clearLevelCosts(); dao.clearQuests(); dao.clearQuestItems()
            dao.clearProjects(); dao.clearProjectPhases(); dao.clearProjectPhaseCosts(); dao.clearBenchNames()
            dao.insertItems(
                d.items.map {
                    ItemEntity(
                        id = it.id, name = it.name, type = it.type, rarity = it.rarity, value = it.value, stackSize = it.stackSize,
                        recipe = it.recipe.orEmpty(), craftQuantity = it.craftQuantity ?: 1, craftBench = it.benches.orEmpty(),
                        stationLevelRequired = it.benchLevel ?: 1, recyclesInto = it.recyclesInto.orEmpty(), questItem = it.questItem == 1,
                    )
                },
            )
            dao.insertModules(d.modules.map { WorkshopModuleEntity(it.id, it.name, it.max) })
            dao.insertLevelCosts(d.modules.flatMap { m -> m.levels.flatMap { l -> l.req.map { (i, q) -> WorkshopLevelCostEntity(m.id, l.level, i, q) } } })
            dao.insertQuests(d.quests.map { QuestEntity(it.id, it.name) })
            dao.insertQuestItems(d.quests.flatMap { q -> q.req.map { (i, n) -> QuestItemEntity(q.id, i, n) } })
            dao.insertProjects(d.projects.mapIndexed { i, p -> ProjectEntity(p.id, p.name, i) })
            dao.insertProjectPhases(d.projects.flatMap { p -> p.phases.map { ProjectPhaseEntity(p.id, it.phase, it.name) } })
            dao.insertProjectPhaseCosts(d.projects.flatMap { p -> p.phases.flatMap { ph -> ph.req.map { (i, q) -> ProjectPhaseCostEntity(p.id, ph.phase, i, q) } } })
            dao.insertBenchNames(d.benches.map { BenchNameEntity(it.key, it.value) })
            dao.setMeta(GameDataMetaEntity(0, d.source, d.builtAt, now, fromBundle))
        }
        _catalog.value = GameCatalog.from(d, fromBundle, now)
    }

    private suspend fun loadFromDb(meta: GameDataMetaEntity): GameCatalog = db.withTransaction {
        val levelCosts = dao.levelCosts().groupBy { it.moduleId to it.level }
        val modules = dao.modules().map { m ->
            val levels = (1..maxOf(m.maxLevel, levelCosts.keys.filter { it.first == m.id }.maxOfOrNull { it.second } ?: 0))
                .map { l -> LevelDto(l, levelCosts[m.id to l].orEmpty().associate { it.itemId to it.qty }) }
            ModuleDto(m.id, m.name, m.maxLevel, levels)
        }
        val questItems = dao.questItems().groupBy { it.questId }
        val quests = dao.quests().map { q -> QuestDto(q.id, q.name, questItems[q.id].orEmpty().associate { it.itemId to it.qty }) }
        val phaseCosts = dao.projectPhaseCosts().groupBy { it.projectId to it.phase }
        val phases = dao.projectPhases().groupBy { it.projectId }
        val projects = dao.projects().map { p ->
            ProjectDto(p.id, p.name, phases[p.id].orEmpty().map { ph ->
                PhaseDto(ph.phase, ph.name, phaseCosts[p.id to ph.phase].orEmpty().associate { it.itemId to it.qty })
            })
        }
        val items = dao.items().map {
            ItemDto(
                id = it.id, name = it.name, type = it.type, rarity = it.rarity, value = it.value, stackSize = it.stackSize,
                recipe = it.recipe.takeIf { r -> r.isNotEmpty() }, benches = it.craftBench, benchLevel = it.stationLevelRequired,
                craftQuantity = it.craftQuantity, recyclesInto = it.recyclesInto.takeIf { r -> r.isNotEmpty() },
                questItem = if (it.questItem) 1 else null,
            )
        }
        GameCatalog.from(
            GameData(meta.source, meta.builtAt, items, dao.benchNames().associate { it.id to it.name }, modules, quests, projects),
            meta.fromBundle, meta.importedAt,
        )
    }

    companion object {
        const val BUNDLED = "gamedata-sources.json"
        private const val MIN_ITEMS = 300
    }
}
