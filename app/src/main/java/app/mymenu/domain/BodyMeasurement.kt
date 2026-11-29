package app.mymenu.domain

import kotlin.math.pow

/** InBody result keys used by the app (others, like segmental values, are kept in [BodyMeasurement.values]). */
object BodyKeys {
    const val HEIGHT = "HT"
    const val WEIGHT = "WT"
    const val PBF = "PBF"
    const val SMM = "SMM"
    const val VISCERAL_LEVEL = "VFALevel"
    const val TBW = "TBW"
    const val WHR = "WHR"
    const val ECW_RATIO = "WED"
}

enum class BodySource { SCALE, MANUAL }

/**
 * One weigh-in: a full InBody H20 result, or a manually entered weight.
 * Derived values follow InBody: fat mass = WT × PBF / 100, FFM = WT − fat, BMR = 370 + 21.6 × FFM.
 */
data class BodyMeasurement(
    val timestamp: Long,
    val values: Map<String, Double>,
    val source: BodySource,
    val serial: String? = null,
    val rawHex: String? = null,
) {
    operator fun get(key: String): Double? = values[key]

    val weight: Double get() = values[BodyKeys.WEIGHT] ?: 0.0
    val heightCm: Double? get() = values[BodyKeys.HEIGHT]?.takeIf { it > 0 }
    val pbf: Double? get() = values[BodyKeys.PBF]?.takeIf { it > 0 }
    val smm: Double? get() = values[BodyKeys.SMM]?.takeIf { it > 0 }
    val visceral: Double? get() = values[BodyKeys.VISCERAL_LEVEL]
    val tbw: Double? get() = values[BodyKeys.TBW]?.takeIf { it > 0 }
    val whr: Double? get() = values[BodyKeys.WHR]?.takeIf { it > 0 }
    val ecwRatio: Double? get() = values[BodyKeys.ECW_RATIO]?.takeIf { it > 0 }
    val fatMass: Double? get() = pbf?.let { weight * it / 100 }
    val fatFreeMass: Double? get() = fatMass?.let { weight - it }
    val bmr: Double? get() = fatFreeMass?.let { 370 + 21.6 * it }

    fun bmi(profileHeightCm: Double?): Double? =
        (heightCm ?: profileHeightCm)?.let { weight / (it / 100).pow(2) }

    val hasComposition: Boolean get() = pbf != null
}

data class BodyProfile(
    val heightCm: Double? = null,
    val birthYear: Int? = null,
    val male: Boolean = true,
    val scaleAddress: String? = null,
    val scaleName: String? = null,
) {
    fun age(currentYear: Int): Int? = birthYear?.let { currentYear - it }
    val isComplete: Boolean get() = heightCm != null && birthYear != null
}
