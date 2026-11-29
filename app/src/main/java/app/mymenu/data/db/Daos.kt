package app.mymenu.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {
    @Query("SELECT * FROM products WHERE barcode = :barcode LIMIT 1")
    suspend fun byBarcode(barcode: String): ProductEntity?

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun byId(id: Long): ProductEntity?

    @Insert
    suspend fun insert(product: ProductEntity): Long

    @Update
    suspend fun update(product: ProductEntity)

    /** Every product with the time [profileId] last logged it (null if never). */
    @Query(
        "SELECT p.*, (SELECT MAX(l.timestamp) FROM log_entries l WHERE l.productId = p.id AND l.profileId = :profileId) AS lastUsed, " +
            "(SELECT l.grams FROM log_entries l WHERE l.productId = p.id AND l.profileId = :profileId " +
            "ORDER BY l.timestamp DESC LIMIT 1) AS lastGrams " +
            "FROM products p",
    )
    suspend fun withLastUse(profileId: Long): List<ProductWithLastUse>
}

data class ProductWithLastUse(
    @Embedded val product: ProductEntity,
    val lastUsed: Long?,
    val lastGrams: Double?,
)

@Dao
interface LogDao {
    @Query(
        "SELECT * FROM log_entries WHERE profileId = :profileId AND timestamp >= :fromMillis AND timestamp < :toMillis " +
            "ORDER BY timestamp",
    )
    fun observeBetween(profileId: Long, fromMillis: Long, toMillis: Long): Flow<List<LogEntryEntity>>

    @Query("SELECT * FROM log_entries WHERE id = :id")
    suspend fun byId(id: Long): LogEntryEntity?

    @Insert
    suspend fun insert(entry: LogEntryEntity): Long

    @Insert
    suspend fun insertAll(entries: List<LogEntryEntity>)

    @Query("SELECT * FROM log_entries WHERE id IN (:ids)")
    suspend fun byIds(ids: Collection<Long>): List<LogEntryEntity>

    /** Recent entries that aren't linked to a product (AI-recognized or quick entries). */
    @Query("SELECT * FROM log_entries WHERE profileId = :profileId AND productId IS NULL ORDER BY timestamp DESC LIMIT :limit")
    suspend fun recentWithoutProduct(profileId: Long, limit: Int): List<LogEntryEntity>

    @Update
    suspend fun update(entry: LogEntryEntity)

    @Delete
    suspend fun delete(entry: LogEntryEntity)

    /** A meal photo is shared by all items recognized from it. */
    @Query("SELECT COUNT(*) FROM log_entries WHERE photoUri = :path")
    suspend fun countWithPhoto(path: String): Int
}

@Dao
interface BodyDao {
    @Query("SELECT * FROM body_measurements WHERE profileId = :profileId ORDER BY timestamp DESC")
    fun observeAll(profileId: Long): Flow<List<BodyMeasurementEntity>>

    @Query("SELECT COUNT(*) FROM body_measurements WHERE profileId = :profileId")
    suspend fun count(profileId: Long): Int

    @Upsert
    suspend fun upsert(entry: BodyMeasurementEntity)

    @Delete
    suspend fun delete(entry: BodyMeasurementEntity)
}

/** Whole-database export and replace, for server backups. */
@Dao
interface BackupDao {
    @Query("SELECT * FROM profiles ORDER BY id")
    suspend fun profiles(): List<ProfileEntity>

    @Query("SELECT * FROM products ORDER BY id")
    suspend fun products(): List<ProductEntity>

    @Query("SELECT * FROM log_entries ORDER BY id")
    suspend fun logEntries(): List<LogEntryEntity>

    @Query("SELECT * FROM body_measurements ORDER BY profileId, timestamp")
    suspend fun bodyMeasurements(): List<BodyMeasurementEntity>

    @Query("DELETE FROM log_entries") suspend fun clearLog()
    @Query("DELETE FROM products") suspend fun clearProducts()
    @Query("DELETE FROM body_measurements") suspend fun clearBody()
    @Query("DELETE FROM profiles") suspend fun clearProfiles()
    @Insert suspend fun insertProfiles(items: List<ProfileEntity>)
    @Insert suspend fun insertProducts(items: List<ProductEntity>)
    @Insert suspend fun insertLog(items: List<LogEntryEntity>)
    @Insert suspend fun insertBody(items: List<BodyMeasurementEntity>)

    /** Products go in before log entries, which reference them by id. */
    @Transaction
    suspend fun replaceAll(
        profiles: List<ProfileEntity>,
        products: List<ProductEntity>,
        log: List<LogEntryEntity>,
        body: List<BodyMeasurementEntity>,
    ) {
        clearLog()
        clearProducts()
        clearBody()
        clearProfiles()
        insertProfiles(profiles)
        insertProducts(products)
        insertLog(log)
        insertBody(body)
    }
}
