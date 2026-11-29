package app.mymenu.data.db

import androidx.room.TypeConverter
import app.mymenu.domain.Micronutrient
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class Converters {
    private val serializer = MapSerializer(String.serializer(), Double.serializer())

    @TypeConverter
    fun microsToJson(micros: Map<Micronutrient, Double>): String =
        Json.encodeToString(serializer, micros.mapKeys { it.key.name })

    /** Keys that no longer exist in [Micronutrient] are dropped instead of failing the read. */
    @TypeConverter
    fun jsonToMicros(json: String): Map<Micronutrient, Double> =
        Json.decodeFromString(serializer, json)
            .mapNotNull { (k, v) -> Micronutrient.entries.find { it.name == k }?.let { it to v } }
            .toMap()

    @TypeConverter
    fun valuesToJson(values: Map<String, Double>): String = Json.encodeToString(serializer, values)

    @TypeConverter
    fun jsonToValues(json: String): Map<String, Double> = Json.decodeFromString(serializer, json)
}
