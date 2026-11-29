package app.mymenu.data.products

import app.mymenu.domain.Nutrients
import app.mymenu.domain.ProductSource

/** A product as returned by a remote source, before it is cached. */
data class FetchedProduct(
    val barcode: String,
    val name: String,
    val brand: String?,
    val source: ProductSource,
    val packageG: Double?,
    val servingG: Double?,
    val imageUrl: String?,
    val per100g: Nutrients,
    val rawJson: String,
)

/** A remote product database. Implementations return null for "not found" and throw on errors. */
interface ProductSourceClient {
    val source: ProductSource
    fun supports(code: String): Boolean = true
    suspend fun byBarcode(code: String): FetchedProduct?
}
