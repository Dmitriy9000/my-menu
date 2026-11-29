package app.mymenu.data

import app.mymenu.data.db.ProductDao
import app.mymenu.data.db.ProductEntity
import app.mymenu.data.db.ProductWithLastUse
import app.mymenu.data.products.FetchedProduct
import app.mymenu.data.products.LookupResult
import app.mymenu.data.products.ProductRepository
import app.mymenu.data.products.ProductSourceClient
import app.mymenu.domain.Nutrients
import app.mymenu.domain.ProductSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ProductRepositoryTest {

    private class FakeDao : ProductDao {
        val rows = mutableMapOf<Long, ProductEntity>()
        override suspend fun byBarcode(barcode: String) = rows.values.firstOrNull { it.barcode == barcode }
        override suspend fun byId(id: Long) = rows[id]
        override suspend fun insert(product: ProductEntity): Long {
            val id = (rows.keys.maxOrNull() ?: 0) + 1
            rows[id] = product.copy(id = id)
            return id
        }
        override suspend fun update(product: ProductEntity) { rows[product.id] = product }
        override suspend fun withLastUse(profileId: Long) = rows.values.map { ProductWithLastUse(it, null, null) }
    }

    private class FakeSource(
        override val source: ProductSource,
        val result: () -> FetchedProduct?,
        val onlyEan13: Boolean = false,
    ) : ProductSourceClient {
        var calls = 0
        override fun supports(code: String) = !onlyEan13 || code.length == 13
        override suspend fun byBarcode(code: String): FetchedProduct? { calls++; return result() }
    }

    private fun fetched(source: ProductSource, kcal: Double = 100.0) = FetchedProduct(
        barcode = "4660202350066", name = "X", brand = null, source = source, packageG = null,
        servingG = null, imageUrl = null, per100g = Nutrients(kcal = kcal), rawJson = "{}",
    )

    @Test fun `VkusVill hit is cached and OFF is not called`() = runTest {
        val dao = FakeDao()
        val vv = FakeSource(ProductSource.VKUSVILL, { fetched(ProductSource.VKUSVILL) })
        val off = FakeSource(ProductSource.OFF, { error("should not be called") })
        val repo = ProductRepository(dao, listOf(vv, off))

        val r = repo.lookup("4660202350066") as LookupResult.Found
        assertEquals(ProductSource.VKUSVILL, r.product.source)
        assertEquals(1, dao.rows.size)

        // Second lookup comes from the cache.
        repo.lookup("4660202350066")
        assertEquals(1, vv.calls)
    }

    @Test fun `falls back to OFF when VkusVill doesn't have it or errors`() = runTest {
        val vv = FakeSource(ProductSource.VKUSVILL, { throw IOException("timeout") })
        val off = FakeSource(ProductSource.OFF, { fetched(ProductSource.OFF) })
        val r = ProductRepository(FakeDao(), listOf(vv, off)).lookup("4660202350066")
        assertEquals(ProductSource.OFF, (r as LookupResult.Found).product.source)
    }

    @Test fun `not found vs failed`() = runTest {
        val none = ProductRepository(FakeDao(), listOf(
            FakeSource(ProductSource.VKUSVILL, { null }),
            FakeSource(ProductSource.OFF, { throw IOException("offline") }),
        ))
        assertTrue(none.lookup("4660202350066") is LookupResult.NotFound)

        val allFailed = ProductRepository(FakeDao(), listOf(
            FakeSource(ProductSource.VKUSVILL, { throw IOException("offline") }),
            FakeSource(ProductSource.OFF, { throw IOException("offline") }),
        ))
        assertTrue(allFailed.lookup("4660202350066") is LookupResult.Failed)
    }

    @Test fun `stale cache is refreshed in place, and kept if refresh fails`() = runTest {
        val dao = FakeDao()
        var fail = false
        val vv = FakeSource(ProductSource.VKUSVILL, { if (fail) throw IOException("x") else fetched(ProductSource.VKUSVILL, kcal = 200.0) })
        val repo = ProductRepository(dao, listOf(vv))
        repo.now = { 0L }
        repo.lookup("4660202350066")

        repo.now = { 31L * 24 * 3600 * 1000 }
        val refreshed = repo.lookup("4660202350066") as LookupResult.Found
        assertEquals(1L, refreshed.product.id)
        assertEquals(1, dao.rows.size)
        assertEquals(2, vv.calls)

        fail = true
        repo.now = { 62L * 24 * 3600 * 1000 }
        assertTrue(repo.lookup("4660202350066") is LookupResult.Found)
    }

    @Test fun `EAN-8 skips EAN-13-only sources`() = runTest {
        val vv = FakeSource(ProductSource.VKUSVILL, { error("no") }, onlyEan13 = true)
        val off = FakeSource(ProductSource.OFF, { fetched(ProductSource.OFF).copy(barcode = "96385074") })
        ProductRepository(FakeDao(), listOf(vv, off)).lookup("96385074")
        assertEquals(0, vv.calls)
    }

    @Test fun `manual save replaces the cached row and survives refresh`() = runTest {
        val dao = FakeDao()
        val vv = FakeSource(ProductSource.VKUSVILL, { fetched(ProductSource.VKUSVILL, kcal = 100.0) })
        val repo = ProductRepository(dao, listOf(vv))
        repo.now = { 0L }
        val cached = (repo.lookup("4660202350066") as LookupResult.Found).product

        // User corrects the values; no id given, matched by barcode.
        val saved = repo.saveManual(cached.copy(id = 0, per100g = Nutrients(kcal = 120.0)))
        assertEquals(cached.id, saved.id)
        assertEquals(ProductSource.MANUAL, saved.source)
        assertEquals(1, dao.rows.size)

        // Months later the lookup still returns the manual values without hitting VkusVill.
        repo.now = { 400L * 24 * 3600 * 1000 }
        val again = (repo.lookup("4660202350066") as LookupResult.Found).product
        assertEquals(120.0, again.per100g.kcal, 1e-9)
        assertEquals(1, vv.calls)
    }

    @Test fun `manual product without barcode is inserted`() = runTest {
        val dao = FakeDao()
        val repo = ProductRepository(dao, emptyList())
        val p = repo.saveManual(ProductEntity(
            barcode = null, name = "Борщ", brand = null, source = ProductSource.MANUAL, servingSizeG = 300.0,
            per100g = Nutrients(kcal = 58.0), imageUrl = null, fetchedAt = 0, rawJson = null,
        ))
        assertTrue(p.id > 0)
    }
}
