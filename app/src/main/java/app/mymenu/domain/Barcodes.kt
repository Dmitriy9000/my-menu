package app.mymenu.domain

object Barcodes {
    private val GS1_GTIN = Regex("^\\u001D?(?:]d2)?01(\\d{14})")

    /**
     * Turns a scanned value into the code used for lookups and caching: EAN-13 (UPC-A gets its
     * leading zero) or EAN-8. Also accepts GS1 DataMatrix ("Честный знак" marking), whose
     * payload starts with AI 01 + GTIN-14. Returns null for values that aren't product codes.
     */
    fun normalize(raw: String): String? {
        val s = raw.trim()
        GS1_GTIN.find(s)?.let { return fromGtin14(it.groupValues[1]) }
        if (s.isEmpty() || !s.all(Char::isDigit)) return null
        return when (s.length) {
            8, 13 -> s
            12 -> "0$s"
            14 -> fromGtin14(s)
            else -> null
        }
    }

    /** GTIN-14 with indicator digit 0 is the EAN-13 with a leading zero; other indicators denote cases/packs. */
    private fun fromGtin14(gtin: String): String = if (gtin.startsWith('0')) gtin.substring(1) else gtin
}
