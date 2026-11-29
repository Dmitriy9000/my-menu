package app.mymenu.data.products

import android.util.Log
import app.mymenu.data.db.LogDao
import app.mymenu.data.db.ProductDao
import app.mymenu.data.db.ProductEntity
import app.mymenu.domain.Barcodes
import app.mymenu.domain.FoodSearch
import app.mymenu.domain.FoodSuggestion
import app.mymenu.domain.ProductSource
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

sealed interface LookupResult {
    data class Found(val product: ProductEntity) : LookupResult
    data class NotFound(val barcode: String) : LookupResult
    data class Failed(val barcode: String, val message: String) : LookupResult
}

/** Barcode lookup: local cache, then each remote source in order; results are cached. */
@Singleton
class ProductRepository @Inject constructor(
    private val dao: ProductDao,
    private val sources: List<@JvmSuppressWildcards ProductSourceClient>,
) {
    internal var now: () -> Long = System::currentTimeMillis

    suspend fun byId(id: Long): ProductEntity? = dao.byId(id)

    /**
     * Everything eaten before, for type-ahead: saved products plus past entries without a product
     * (de-duplicated by name, newest kept). Nutrients of the latter are converted back to per 100 g.
     */
    suspend fun suggestionCandidates(logDao: LogDao, profileId: Long): List<FoodSuggestion> {
        val products = dao.withLastUse(profileId).map { (p, lastUsed, lastGrams) ->
            FoodSuggestion(p.name, p.brand, p.per100g, p.id, lastUsed ?: p.fetchedAt, lastGrams ?: p.servingSizeG)
        }
        val productNames = products.map { FoodSearch.normalize(it.name) }.toSet()
        val loose = logDao.recentWithoutProduct(profileId, 500)
            .filter { it.grams > 0 }
            .distinctBy { FoodSearch.normalize(it.name) }
            .filter { FoodSearch.normalize(it.name) !in productNames }
            .map { FoodSuggestion(it.name, null, it.nutrients.scaled(100.0 / it.grams), null, it.timestamp, it.grams) }
        return products + loose
    }

    suspend fun lookup(rawCode: String): LookupResult {
        val code = Barcodes.normalize(rawCode) ?: return LookupResult.NotFound(rawCode)
        val cached = dao.byBarcode(code)
        if (cached != null && !isStale(cached)) {
            Log.d(TAG, "$code: cache hit (${cached.source})")
            return LookupResult.Found(cached)
        }

        val errors = mutableListOf<String>()
        var tried = 0
        for (client in sources.filter { it.supports(code) }) {
            tried++
            val fetched = try {
                client.byBarcode(code).also { Log.d(TAG, "$code: ${client.source} -> ${it?.name ?: "not found"}") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "$code: ${client.source} failed", e)
                errors += e.message ?: e.javaClass.simpleName
                null
            }
            if (fetched != null) return LookupResult.Found(save(fetched, cached))
        }
        return when {
            // A stale cache entry beats nothing when the refresh fails.
            cached != null -> LookupResult.Found(cached)
            tried > 0 && errors.size == tried -> LookupResult.Failed(code, errors.joinToString("; "))
            else -> LookupResult.NotFound(code)
        }
    }

    /**
     * Saves a product entered or corrected by hand. It's marked MANUAL so the periodic refresh
     * never overwrites it, and it replaces any cached row with the same barcode.
     */
    suspend fun saveManual(product: ProductEntity): ProductEntity {
        val existing = (product.id.takeIf { it != 0L }?.let { dao.byId(it) })
            ?: product.barcode?.let { dao.byBarcode(it) }
        val entity = product.copy(id = existing?.id ?: 0, source = ProductSource.MANUAL, fetchedAt = now())
        return if (existing != null) {
            dao.update(entity)
            entity
        } else {
            entity.copy(id = dao.insert(entity))
        }
    }

    private fun isStale(p: ProductEntity): Boolean =
        p.source in REFRESHABLE && now() - p.fetchedAt > MAX_AGE_MS

    private suspend fun save(f: FetchedProduct, existing: ProductEntity?): ProductEntity {
        val entity = ProductEntity(
            id = existing?.id ?: 0,
            barcode = f.barcode,
            name = f.name,
            brand = f.brand,
            source = f.source,
            servingSizeG = f.servingG,
            packageSizeG = f.packageG,
            per100g = f.per100g,
            imageUrl = f.imageUrl,
            fetchedAt = now(),
            rawJson = f.rawJson,
        )
        return if (existing != null) {
            dao.update(entity)
            entity
        } else {
            entity.copy(id = dao.insert(entity))
        }
    }

    private companion object {
        const val TAG = "ProductLookup"
        val REFRESHABLE = setOf(ProductSource.VKUSVILL, ProductSource.OFF)
        const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000
    }
}
