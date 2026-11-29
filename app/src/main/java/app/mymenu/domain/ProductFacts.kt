package app.mymenu.domain

/** Product data read from a label photo or estimated from a name, used to prefill the manual form. */
data class ProductFacts(
    val found: Boolean,
    val name: String,
    val brand: String?,
    val packageG: Double?,
    val servingG: Double?,
    val per100g: Nutrients,
    val notes: String,
)
