package app.mymenu.data.backup

import app.mymenu.data.db.BodyMeasurementEntity
import app.mymenu.data.db.LogEntryEntity
import app.mymenu.data.db.ProductEntity
import app.mymenu.data.db.ProfileEntity
import app.mymenu.domain.ActivityLevel
import app.mymenu.domain.BodySource
import app.mymenu.domain.Meal
import app.mymenu.domain.Micronutrient
import app.mymenu.domain.Nutrients
import app.mymenu.domain.ProductSource
import app.mymenu.domain.Profiles
import app.mymenu.domain.WeightGoal
import kotlinx.serialization.Serializable

/**
 * Everything the app knows, as stored on the backup server. Its own types rather than the Room
 * entities, so the database can change without breaking old backups. Secrets (the OpenAI key and
 * the backup token) and meal photos are never included.
 */
@Serializable
data class Snapshot(
    val format: Int = FORMAT,
    val appVersion: String,
    val profiles: List<ProfileDto> = emptyList(),
    val products: List<ProductDto>,
    val logEntries: List<LogEntryDto>,
    val bodyMeasurements: List<BodyDto>,
    /** Format 1 only: the settings, from before they belonged to a profile. */
    val settings: SettingsDto? = null,
) {
    companion object {
        /** 2: profiles, and profileId on entries and measurements. 1 is still restorable (all data goes to profile 1). */
        const val FORMAT = 2
    }
}

@Serializable
data class ProfileDto(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val settings: SettingsDto? = null,
)

@Serializable
data class SettingsDto(
    val model: String,
    val goalKcal: Int,
    val goalProteinG: Int,
    val goalFatG: Int,
    val goalCarbsG: Int,
    val heightCm: Double? = null,
    val birthYear: Int? = null,
    val male: Boolean = true,
    val scaleAddress: String? = null,
    val scaleName: String? = null,
    val activity: String = ActivityLevel.LIGHT.name,
    val weightGoal: String = WeightGoal.MAINTAIN.name,
)

@Serializable
data class NutrientsDto(
    val kcal: Double,
    val protein: Double,
    val fat: Double,
    val carbs: Double,
    val sugar: Double? = null,
    val fiber: Double? = null,
    val saturatedFat: Double? = null,
    val salt: Double? = null,
    val micros: Map<String, Double> = emptyMap(),
)

@Serializable
data class ProductDto(
    val id: Long,
    val barcode: String? = null,
    val name: String,
    val brand: String? = null,
    val source: String,
    val servingSizeG: Double? = null,
    val packageSizeG: Double? = null,
    val per100g: NutrientsDto,
    val imageUrl: String? = null,
    val fetchedAt: Long,
    val rawJson: String? = null,
)

@Serializable
data class LogEntryDto(
    val id: Long,
    val profileId: Long = Profiles.DEFAULT_ID,
    val timestamp: Long,
    val meal: String,
    val productId: Long? = null,
    val name: String,
    val grams: Double,
    val nutrients: NutrientsDto,
    val photo: String? = null,
    val source: String,
)

@Serializable
data class BodyDto(
    val profileId: Long = Profiles.DEFAULT_ID,
    val timestamp: Long,
    val weight: Double,
    val values: Map<String, Double>,
    val source: String,
    val serial: String? = null,
    val rawHex: String? = null,
)

// Maps are sorted so the same data always serializes to the same bytes (the server skips duplicates by hash).

internal fun Nutrients.toDto() = NutrientsDto(
    kcal, protein, fat, carbs, sugar, fiber, saturatedFat, salt,
    micros.mapKeys { it.key.name }.toSortedMap(),
)

internal fun NutrientsDto.toDomain() = Nutrients(
    kcal, protein, fat, carbs, sugar, fiber, saturatedFat, salt,
    micros.mapNotNull { (k, v) -> Micronutrient.entries.find { it.name == k }?.let { it to v } }.toMap(),
)

private inline fun <reified E : Enum<E>> enumOr(name: String, fallback: E): E =
    enumValues<E>().find { it.name == name } ?: fallback

internal fun ProductEntity.toDto() = ProductDto(
    id, barcode, name, brand, source.name, servingSizeG, packageSizeG, per100g.toDto(), imageUrl, fetchedAt, rawJson,
)

internal fun ProductDto.toEntity() = ProductEntity(
    id = id, barcode = barcode, name = name, brand = brand, source = enumOr(source, ProductSource.MANUAL),
    servingSizeG = servingSizeG, packageSizeG = packageSizeG, per100g = per100g.toDomain(),
    imageUrl = imageUrl, fetchedAt = fetchedAt, rawJson = rawJson,
)

/** Only the photo's file name is kept: the files themselves aren't backed up. */
internal fun LogEntryEntity.toDto() = LogEntryDto(
    id, profileId, timestamp, meal.name, productId, name, grams, nutrients.toDto(), photoUri?.substringAfterLast('/'), source.name,
)

/** [photoPath] resolves a backed-up photo name to a local file path, or null if the file isn't on this phone. */
internal fun LogEntryDto.toEntity(photoPath: (String) -> String?) = LogEntryEntity(
    id = id, profileId = profileId, timestamp = timestamp, meal = enumOr(meal, Meal.SNACK), productId = productId, name = name,
    grams = grams, nutrients = nutrients.toDomain(), photoUri = photo?.let(photoPath),
    source = enumOr(source, ProductSource.MANUAL),
)

internal fun BodyMeasurementEntity.toDto() = BodyDto(profileId, timestamp, weight, values.toSortedMap(), source.name, serial, rawHex)

internal fun BodyDto.toEntity() = BodyMeasurementEntity(
    profileId, timestamp, weight, values, enumOr(source, BodySource.SCALE), serial, rawHex,
)

internal fun ProfileEntity.toDto(settings: SettingsDto?) = ProfileDto(id, name, createdAt, settings)

internal fun ProfileDto.toEntity() = ProfileEntity(id, name, createdAt)
