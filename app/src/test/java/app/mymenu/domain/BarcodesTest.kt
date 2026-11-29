package app.mymenu.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BarcodesTest {
    @Test fun `EAN-13 and EAN-8 pass through`() {
        assertEquals("4660202350066", Barcodes.normalize("4660202350066"))
        assertEquals("96385074", Barcodes.normalize(" 96385074 "))
    }

    @Test fun `UPC-A gets a leading zero`() = assertEquals("0012345678905", Barcodes.normalize("012345678905"))

    @Test fun `GS1 DataMatrix yields the GTIN as EAN-13`() {
        assertEquals("4660202350066", Barcodes.normalize("\u001D0104660202350066215abcde\u001D93dGVz"))
        assertEquals("4660202350066", Barcodes.normalize("0104660202350066215abcde"))
    }

    @Test fun `non-product codes are rejected`() {
        assertNull(Barcodes.normalize("https://example.com"))
        assertNull(Barcodes.normalize("12345"))
        assertNull(Barcodes.normalize(""))
    }
}
