package app.mymenu.data

import app.mymenu.data.body.BodyRepository
import app.mymenu.data.scale.H20Protocol
import app.mymenu.domain.BodySource
import org.junit.Assert.assertEquals
import org.junit.Test

class MyBodyImportTest {
    @Test fun `parses My Body measurements json`() {
        val json = """[
          {"t":1700000000000,"serial":"H20N123","raw":"02 48","v":{"HT":175.0,"WT":78.5,"PBF":21.0,"SMM":34.0,"VFALevel":6.0}},
          {"t":1,"serial":null,"raw":"","v":{"WT":0.0}}
        ]"""
        val list = BodyRepository.parseMyBodyJson(json)
        assertEquals(1, list.size) // zero-weight junk skipped
        val m = list[0]
        assertEquals(78.5, m.weight, 1e-9)
        assertEquals(21.0, m.pbf!!, 1e-9)
        assertEquals("H20N123", m.serial)
        assertEquals(BodySource.SCALE, m.source)
        assertEquals(78.5 * 0.79, m.fatFreeMass!!, 1e-9)
    }

    @Test fun `scale sample frame round-trips into a measurement`() {
        val r = H20Protocol.parseResult(H20Protocol.sampleResultFrame(weightKg = 76.4, pbf = 18.6))
        assertEquals(76.4, r.values["WT"]!!, 1e-9)
        assertEquals(18.6, r.values["PBF"]!!, 1e-9)
    }
}
