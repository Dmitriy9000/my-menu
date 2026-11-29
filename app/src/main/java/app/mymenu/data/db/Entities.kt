package app.mymenu.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.mymenu.domain.BodySource
import app.mymenu.domain.Meal
import app.mymenu.domain.Nutrients
import app.mymenu.domain.ProductSource

/** A person whose diary and body data are kept apart from others'. Products are shared by all profiles. */
@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

/** Cached product from VkusVill / Open Food Facts, or one entered manually. */
@Entity(tableName = "products", indices = [Index(value = ["barcode"], unique = true)])
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val barcode: String?,
    val name: String,
    val brand: String?,
    val source: ProductSource,
    val servingSizeG: Double?,
    val packageSizeG: Double? = null,
    @Embedded(prefix = "n_") val per100g: Nutrients,
    val imageUrl: String?,
    val fetchedAt: Long,
    /** Original API payload, kept so the parser can be improved without refetching. */
    val rawJson: String?,
)

/**
 * One logged food. [nutrients] is a snapshot of the absolute amount eaten, so history doesn't
 * change if the cached product is refreshed later.
 */
@Entity(
    tableName = "log_entries",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("timestamp"), Index("productId"), Index("profileId", "timestamp")],
)
data class LogEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(defaultValue = "1") val profileId: Long,
    val timestamp: Long,
    val meal: Meal,
    val productId: Long?,
    val name: String,
    val grams: Double,
    @Embedded(prefix = "n_") val nutrients: Nutrients,
    val photoUri: String?,
    val source: ProductSource,
)

/** A weigh-in from the InBody scale or entered by hand; [values] holds every key the scale reported. */
@Entity(tableName = "body_measurements", primaryKeys = ["profileId", "timestamp"])
data class BodyMeasurementEntity(
    @ColumnInfo(defaultValue = "1") val profileId: Long,
    val timestamp: Long,
    val weight: Double,
    val values: Map<String, Double>,
    val source: BodySource,
    val serial: String?,
    val rawHex: String?,
)
