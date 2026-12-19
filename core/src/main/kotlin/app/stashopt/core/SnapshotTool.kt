package app.stashopt.core

import kotlinx.serialization.json.*
import java.io.File

/** Build-time tool: turns downloaded MetaForge pages + community.json into the bundled gamedata.json. */
fun main(args: Array<String>) {
    require(args.size == 4 && args.all { it.isNotEmpty() }) { "usage: <metaforge dir> <community.json> <arctracker.json> <out.json>" }
    val dir = File(args[0])
    fun pages(prefix: String) = dir.listFiles { f -> f.name.startsWith(prefix) && f.name.endsWith(".json") }!!
        .sortedBy { it.name }
        .flatMap { (Json.parseToJsonElement(it.readText()).jsonObject["data"] as JsonArray).map { e -> e.jsonObject } }
    val items = pages("mf_items_")
    val quests = pages("mf_quests_")
    val community = Json.parseToJsonElement(File(args[1]).readText()).jsonObject
    val workshop = Workshop.parseBundled(File(args[2]).readText())
    val (data, rep) = GameDataBuilder.build(items, quests, community, System.currentTimeMillis(), workshop)
    File(args[3]).writeText(GameDataBuilder.encode(data))
    println("items=${rep.items} goals=${rep.goals} stations=${data.stations.size} research=${data.items.count { it.rp > 0 }} dropped=${rep.dropped} unmatchedCommunity=${rep.unmatchedCommunity}")
}
