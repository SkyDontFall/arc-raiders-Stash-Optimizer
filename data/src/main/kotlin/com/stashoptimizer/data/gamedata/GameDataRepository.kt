package com.stashoptimizer.data.gamedata

import android.content.Context
import androidx.room.withTransaction
import com.stashoptimizer.core.arc.ArcParsing
import com.stashoptimizer.core.gamedata.GameData
import com.stashoptimizer.core.gamedata.ItemDto
import com.stashoptimizer.core.gamedata.LevelDto
import com.stashoptimizer.core.gamedata.ModuleDto
import com.stashoptimizer.core.gamedata.PhaseDto
import com.stashoptimizer.core.gamedata.ProjectDto
import com.stashoptimizer.core.gamedata.QuestDto
import com.stashoptimizer.data.arc.ArcResult
import com.stashoptimizer.data.arc.ArcTrackerClient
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton

sealed class RefreshResult {
    data class Updated(val items: Int, val filledFromArcTracker: Int) : RefreshResult()
    data object AlreadyCurrent : RefreshResult()
    data class Failed(val message: String) : RefreshResult()
}

/**
 * Game data: imported from the bundled assets/gamedata.json on first launch (so the app works offline at once),
 * refreshed from GitHub on demand and weekly.
 */
@Singleton
class GameDataRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: StashDatabase,
    private val github: GitHubGameData,
    private val arc: ArcTrackerClient,
    private val prefs: AppPrefs,
) {
    private val dao = db.gameData()
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private val _catalog = MutableStateFlow<GameCatalog?>(null)
    val catalogFlow: StateFlow<GameCatalog?> = _catalog.asStateFlow()

    private val _progress = MutableStateFlow<String?>(null)
    /** What a running refresh is doing, for the Settings screen. Null when idle. */
    val progress: StateFlow<String?> = _progress.asStateFlow()

    suspend fun catalog(): GameCatalog = _catalog.value ?: run { ensureLoaded(); _catalog.filterNotNull().first() }

    /** Loads game data into memory, importing the bundled copy if the database has none. */
    suspend fun ensureLoaded() = mutex.withLock {
        if (_catalog.value != null) return@withLock
        val meta = dao.meta()
        if (meta == null) {
            val bundled = readBundled()
            save(bundled, fromBundle = true)
        } else {
            _catalog.value = loadFromDb(meta)
        }
    }

    private suspend fun readBundled(): GameData = withContext(Dispatchers.IO) {
        context.assets.open(BUNDLED).bufferedReader().use { json.decodeFromString<GameData>(it.readText()) }
    }

    /**
     * Re-downloads game data from GitHub when it changed (or always when [force]). Then fills items it still lacks,
     * among [neededIds] (your stash), from ARC Tracker's public item list.
     */
    suspend fun refresh(force: Boolean, neededIds: Set<String>): RefreshResult = mutex.withLock {
        try {
            _progress.value = "Checking GitHub for new game data…"
            val tree = github.tree()
            val oldHashes = prefs.treeHashes()
            if (!force && oldHashes.isNotEmpty() && oldHashes == tree.hashes) {
                prefs.setTreeHashes(tree.hashes, System.currentTimeMillis())
                return@withLock RefreshResult.AlreadyCurrent
            }
            var data = github.download(tree) { done, total -> _progress.value = "Downloading game data: $done of $total files" }
            if (data.items.size < MIN_ITEMS) return@withLock RefreshResult.Failed("The game data on GitHub looks incomplete, so the current data was kept.")
            val missing = neededIds - data.items.map { it.id }.toSet()
            var filled = 0
            if (missing.isNotEmpty()) {
                _progress.value = "Looking up ${missing.size} newer items on ARC Tracker…"
                val extra = fillFromArcTracker(missing)
                filled = extra.size
                data = data.copy(items = (data.items + extra).sortedBy { it.id })
            }
            save(data, fromBundle = false)
            prefs.setTreeHashes(tree.hashes, System.currentTimeMillis())
            RefreshResult.Updated(data.items.size, filled)
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnknownHostException) {
            RefreshResult.Failed("No internet connection. The game data you have keeps working.")
        } catch (e: GitHubGameData.HttpStatusException) {
            RefreshResult.Failed(
                if (e.code == 403 || e.code == 429) "GitHub is limiting downloads right now. Try again in an hour."
                else "GitHub had a problem (error ${e.code}). Try again later.",
            )
        } catch (e: IOException) {
            RefreshResult.Failed("The download didn't finish. Check your connection and try again.")
        } catch (e: Exception) {
            RefreshResult.Failed("The new game data couldn't be read, so the current data was kept.")
        } finally {
            _progress.value = null
        }
    }

    /** Public /api/items, read leniently. Only items that are in your stash and missing from game data are taken. */
    private suspend fun fillFromArcTracker(ids: Set<String>): List<ItemDto> {
        val r = arc.publicItems() as? ArcResult.Ok ?: return emptyList()
        val list = ArcParsing.findList(ArcParsing.data(r.value)) ?: return emptyList()
        return list.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = (o["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            if (id !in ids) return@mapNotNull null
            val name = when (val n = o["name"]) {
                is JsonObject -> (n["en"] as? JsonPrimitive)?.content
                is JsonPrimitive -> n.content
                else -> null
            } ?: id
            fun int(k: String) = (o[k] as? JsonPrimitive)?.content?.toDoubleOrNull()?.toInt()
            ItemDto(
                id = id,
                name = name,
                type = (o["type"] as? JsonPrimitive)?.content ?: "Misc",
                rarity = (o["rarity"] as? JsonPrimitive)?.content,
                value = int("value") ?: 0,
                stackSize = (int("stackSize") ?: int("stack_size") ?: 1).coerceAtLeast(1),
            )
        }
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
        const val BUNDLED = "gamedata.json"
        private const val MIN_ITEMS = 100
    }
}
