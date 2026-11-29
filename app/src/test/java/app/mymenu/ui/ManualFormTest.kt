package app.mymenu.ui

import app.mymenu.domain.Meal
import app.mymenu.ui.manual.Field
import app.mymenu.ui.manual.ManualForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualFormTest {
    private fun form(vararg v: Pair<Field, String>) = ManualForm(values = mapOf(Field.GRAMS to "100", *v), meal = Meal.LUNCH)

    @Test fun `milk label is valid, comma decimals accepted`() {
        val f = form(Field.NAME to "Молоко 2,5%", Field.KCAL to "53", Field.PROTEIN to "2,9", Field.FAT to "2,5", Field.CARBS to "4,7", Field.GRAMS to "250")
        assertTrue(f.valid)
        assertFalse(f.kcalMismatch)
        assertEquals(132.5, f.amount!!.kcal, 1e-9)
        assertEquals(7.25, f.amount!!.protein, 1e-9)
    }

    @Test fun `calories computed from macros when left empty`() {
        val f = form(Field.NAME to "X", Field.PROTEIN to "10", Field.FAT to "10", Field.CARBS to "10")
        assertEquals(170.0, f.kcal, 1e-9)
        assertTrue(f.valid)
    }

    @Test fun `calories-only entry is fine`() {
        assertTrue(form(Field.NAME to "Перекус", Field.KCAL to "300").valid)
    }

    @Test fun `typo in calories is flagged but not blocking`() {
        val f = form(Field.NAME to "X", Field.KCAL to "530", Field.PROTEIN to "2.9", Field.FAT to "2.5", Field.CARBS to "4.7")
        assertTrue(f.kcalMismatch)
        assertTrue(f.valid)
    }

    @Test fun `per-serving values over 100 g are blocked`() {
        val f = form(Field.NAME to "X", Field.KCAL to "500", Field.PROTEIN to "30", Field.FAT to "20", Field.CARBS to "60")
        assertTrue(f.macrosOver100)
        assertFalse(f.valid)
    }

    @Test fun `invalid input`() {
        assertFalse(form(Field.KCAL to "100").valid) // no name
        assertFalse(form(Field.NAME to "X", Field.KCAL to "abc").valid)
        assertFalse(form(Field.NAME to "X", Field.KCAL to "100", Field.GRAMS to "0").valid)
        assertFalse(form(Field.NAME to "X").valid) // no energy at all
        assertTrue(form(Field.NAME to "X", Field.KCAL to "100", Field.SALT to "-1").invalid(Field.SALT))
    }

    @Test fun `optional fields stay null when blank`() {
        val n = form(Field.NAME to "X", Field.KCAL to "100", Field.SUGAR to "").per100g
        assertNull(n.sugar)
        assertNull(n.salt)
    }
}
