package com.stashoptimizer.data.db

import androidx.room.TypeConverter
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class Converters {
    private val json = Json { ignoreUnknownKeys = true }
    private val mapSer = MapSerializer(String.serializer(), Int.serializer())
    private val listSer = ListSerializer(String.serializer())

    @TypeConverter fun mapToString(m: Map<String, Int>): String = json.encodeToString(mapSer, m)
    @TypeConverter fun stringToMap(s: String): Map<String, Int> = runCatching { json.decodeFromString(mapSer, s) }.getOrDefault(emptyMap())
    @TypeConverter fun listToString(l: List<String>): String = json.encodeToString(listSer, l)
    @TypeConverter fun stringToList(s: String): List<String> = runCatching { json.decodeFromString(listSer, s) }.getOrDefault(emptyList())
}
