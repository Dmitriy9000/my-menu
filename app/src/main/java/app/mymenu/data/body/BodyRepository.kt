package app.mymenu.data.body

import android.content.Context
import android.util.Log
import app.mymenu.data.profile.ActiveProfile
import app.mymenu.data.db.BodyDao
import app.mymenu.data.db.BodyMeasurementEntity
import app.mymenu.data.scale.ScaleResult
import app.mymenu.data.settings.SettingsRepository
import app.mymenu.domain.BodyKeys
import app.mymenu.domain.BodyMeasurement
import app.mymenu.domain.BodySource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BodyRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: BodyDao,
    private val settings: SettingsRepository,
    private val profile: ActiveProfile,
) {
    /** Newest first. */
    val measurements: Flow<List<BodyMeasurement>> = dao.observeAll(profile.id).map { list -> list.map { it.toDomain() } }

    suspend fun addScaleResult(result: ScaleResult, at: Long = System.currentTimeMillis()) =
        dao.upsert(BodyMeasurement(at, result.values, BodySource.SCALE, result.serial, result.rawHex).toEntity(profile.id))

    suspend fun addManualWeight(kg: Double, at: Long) =
        dao.upsert(BodyMeasurement(at, mapOf(BodyKeys.WEIGHT to kg), BodySource.MANUAL).toEntity(profile.id))

    suspend fun delete(m: BodyMeasurement) = dao.delete(m.toEntity(profile.id))

    /**
     * One-time import of My Body data copied to files/import/: `mybody_measurements.json`
     * (My Body's own format) and optionally `mybody_profile.json`. Files are deleted afterwards.
     */
    suspend fun importLegacyIfPresent() = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "import")
        val measurementsFile = File(dir, "mybody_measurements.json")
        val profileFile = File(dir, "mybody_profile.json")
        runCatching {
            if (measurementsFile.exists()) {
                val imported = parseMyBodyJson(measurementsFile.readText())
                imported.forEach { dao.upsert(it.toEntity(profile.id)) }
                Log.i(TAG, "imported ${imported.size} My Body measurements")
                measurementsFile.delete()
            }
            if (profileFile.exists()) {
                val p = Json.parseToJsonElement(profileFile.readText()).jsonObject
                val height = p["height"]?.jsonPrimitive?.doubleOrNull
                val year = p["birthYear"]?.jsonPrimitive?.intOrNull
                if (height != null && year != null) {
                    settings.setBodyProfile(height, year, p["male"]?.jsonPrimitive?.booleanOrNull ?: true)
                }
                p["scaleAddress"]?.jsonPrimitive?.contentOrNull?.let { settings.setScale(it, p["scaleName"]?.jsonPrimitive?.contentOrNull) }
                Log.i(TAG, "imported My Body profile")
                profileFile.delete()
            }
        }.onFailure { Log.w(TAG, "My Body import failed", it) }
    }

    suspend fun toCsv(profileHeightCm: Double?): String {
        val items = dao.observeAllOnce()
        val keys = items.flatMap { it.values.keys }.distinct()
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())
        fun d(v: Double?) = v?.let { String.format(Locale.US, "%.1f", it) } ?: ""
        return buildString {
            append("date,source,").append(keys.joinToString(",")).append(",BMI,FatMass,FFM,BMR,serial\n")
            items.sortedBy { it.timestamp }.forEach { m ->
                append(fmt.format(Instant.ofEpochMilli(m.timestamp))).append(',').append(m.source.name).append(',')
                append(keys.joinToString(",") { m.values[it]?.toString() ?: "" }).append(',')
                append(listOf(m.bmi(profileHeightCm), m.fatMass, m.fatFreeMass, m.bmr).joinToString(",") { d(it) })
                append(',').append(m.serial ?: "").append('\n')
            }
        }
    }

    private suspend fun BodyDao.observeAllOnce(): List<BodyMeasurement> = observeAll(profile.id).first().map { it.toDomain() }

    companion object {
        private const val TAG = "BodyRepository"

        /** My Body stored `[{"t": millis, "serial": ..., "raw": hex, "v": {key: value}}]`. */
        internal fun parseMyBodyJson(text: String): List<BodyMeasurement> =
            Json.parseToJsonElement(text).jsonArray.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val t = o["t"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val v = (o["v"] as? JsonObject)?.mapNotNull { (k, value) -> value.jsonPrimitive.doubleOrNull?.let { k to it } }?.toMap()
                    ?: return@mapNotNull null
                if ((v[BodyKeys.WEIGHT] ?: 0.0) <= 0) return@mapNotNull null
                BodyMeasurement(
                    timestamp = t,
                    values = v,
                    source = BodySource.SCALE,
                    serial = o["serial"]?.jsonPrimitive?.contentOrNull,
                    rawHex = o["raw"]?.jsonPrimitive?.contentOrNull,
                )
            }
    }
}

internal fun BodyMeasurementEntity.toDomain() = BodyMeasurement(timestamp, values, source, serial, rawHex)
internal fun BodyMeasurement.toEntity(profileId: Long) = BodyMeasurementEntity(profileId, timestamp, weight, values, source, serial, rawHex)
