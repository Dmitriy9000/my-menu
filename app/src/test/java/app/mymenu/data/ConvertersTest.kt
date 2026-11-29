package app.mymenu.data

import app.mymenu.data.db.Converters
import app.mymenu.domain.Micronutrient
import org.junit.Assert.assertEquals
import org.junit.Test

class ConvertersTest {
    private val c = Converters()

    @Test fun `micros round-trip`() {
        val micros = mapOf(Micronutrient.VITAMIN_C to 12.5, Micronutrient.IRON to 1.0)
        assertEquals(micros, c.jsonToMicros(c.microsToJson(micros)))
    }

    @Test fun `unknown micronutrient keys are dropped`() {
        assertEquals(mapOf(Micronutrient.ZINC to 2.0), c.jsonToMicros("""{"ZINC":2.0,"UNOBTAINIUM":5.0}"""))
    }
}
