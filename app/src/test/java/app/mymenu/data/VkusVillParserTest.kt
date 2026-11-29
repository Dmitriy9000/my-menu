package app.mymenu.data

import app.mymenu.data.products.VkusVillParser
import app.mymenu.domain.Micronutrient
import app.mymenu.domain.ProductSource
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class VkusVillParserTest {

    @Test fun `single-supplier product`() {
        val (raw, payload) = Fixtures.vkusVillPayload("vkusvill/single.json")
        val p = VkusVillParser.parseProduct("4660202350066", payload["data"]!!.jsonObject, raw)!!
        assertEquals("Творожник с черной смородиной", p.name)
        assertEquals(ProductSource.VKUSVILL, p.source)
        assertEquals(140.0, p.packageG!!, 1e-9)
        with(p.per100g) {
            assertEquals(240.5, kcal, 1e-9)
            assertEquals(8.2, protein, 1e-9)
            assertEquals(13.3, fat, 1e-9)
            assertEquals(22.0, carbs, 1e-9)
            assertEquals(8.6, sugar!!, 1e-9)
            assertNull(salt)
        }
        assertNotNull(p.imageUrl)
    }

    @Test fun `multi-supplier product averages the segments and decodes entities`() {
        val (raw, payload) = Fixtures.vkusVillPayload("vkusvill/multi_supplier.json")
        val p = VkusVillParser.parseProduct("2100100240431", payload["data"]!!.jsonObject, raw)!!
        assertEquals("Плов с курицей", p.name)
        assertEquals(250.0, p.packageG!!, 1e-9)
        // Every supplier segment is roughly 150–200 kcal; the average must be in range, not a sum.
        assert(p.per100g.kcal in 140.0..210.0) { "kcal ${p.per100g.kcal}" }
        assertNotNull(p.per100g.salt)
    }

    @Test fun `micronutrients from separate properties`() {
        val (raw, payload) = Fixtures.vkusVillPayload("vkusvill/with_micros.json")
        val p = VkusVillParser.parseProduct("0000000000000", payload["data"]!!.jsonObject, raw)!!
        assertEquals("Кефир 3,2%, 1000 г", p.name)
        assertEquals(1000.0, p.packageG!!, 1e-9)
        assertEquals(120.0, p.per100g.micros[Micronutrient.CALCIUM]!!, 1e-9)
        assertEquals(95.0, p.per100g.micros[Micronutrient.PHOSPHORUS]!!, 1e-9)
        assertEquals(0.37, p.per100g.micros[Micronutrient.VITAMIN_B12]!!, 1e-9)
    }

    @Test fun `nutrition text variants`() {
        val juice = VkusVillParser.parseNutrition("углеводы 10 г; 40 ккал")!!
        assertEquals(40.0, juice.kcal, 1e-9)
        assertEquals(0.0, juice.protein, 1e-9)

        val chocolate = VkusVillParser.parseNutrition(
            "белки 6.5 г, жиры 42.6 г, углеводы 49.3 г,, в том числе сахара (общие) - 41.7 г; 606.6 ккал",
        )!!
        assertEquals(41.7, chocolate.sugar!!, 1e-9)

        val salad = VkusVillParser.parseNutrition(
            "ООО \"ПОЛЯНА\": белки 1,2 г, жиры 5.2 г, в том числе насыщенные жиры - 1 г, углеводы 11.4 г, " +
                "в том числе сахара (общие) - 2.7 г, в том числе добавленный сахар - 0.5 г, соль - 0.7 г; 97.2 ккал",
        )!!
        assertEquals(1.2, salad.protein, 1e-9)
        assertEquals(5.2, salad.fat, 1e-9)
        assertEquals(1.0, salad.saturatedFat!!, 1e-9)
        assertEquals(2.7, salad.sugar!!, 1e-9)
        assertEquals(0.7, salad.salt!!, 1e-9)

        val noKcal = VkusVillParser.parseNutrition("белки 10 г, жиры 10 г, углеводы 10 г")!!
        assertEquals(170.0, noKcal.kcal, 1e-9)

        assertNull(VkusVillParser.parseNutrition("нет данных"))
    }

    @Test fun `micro property names and units`() {
        assertEquals(Micronutrient.VITAMIN_B12 to 0.37, VkusVillParser.parseMicro("Витамин В12", "0,37 мкг")) // Cyrillic В
        assertEquals(Micronutrient.VITAMIN_C to 12.0, VkusVillParser.parseMicro("Витамин C", "12 мг"))
        assertEquals(Micronutrient.CALCIUM to 1000.0, VkusVillParser.parseMicro("Кальций", "1 г"))
        assertNull(VkusVillParser.parseMicro("Важно о витаминах", "Данные носят справочный характер"))
        assertNull(VkusVillParser.parseMicro("Витамин D", "400 МЕ"))
    }

    @Test fun `suppliers listed after the values (eggs, scanned on device)`() {
        val (raw, payload) = Fixtures.vkusVillPayload("vkusvill/suppliers_suffix.json")
        val p = VkusVillParser.parseProduct("2100101035135", payload["data"]!!.jsonObject, raw)!!
        assertEquals("Яйцо куриное высшей категории СВ, 10 шт", p.name)
        with(p.per100g) {
            assertEquals(157.1, kcal, 1e-9)
            assertEquals(12.7, protein, 1e-9)
            assertEquals(11.5, fat, 1e-9)
            assertEquals(0.7, carbs, 1e-9)
            assertEquals(260.0, micros[Micronutrient.VITAMIN_A]!!, 1e-9)
            assertEquals(30.7, micros[Micronutrient.SELENIUM]!!, 1e-9)
        }
        assertEquals(750.0, p.packageG!!, 1e-9)
        assertEquals(75.0, p.servingG!!, 1e-9) // one egg
    }

    @Test fun `supplier prefix and suffix are stripped`() {
        assertEquals(" белки 3 г; 57 ккал", VkusVillParser.stripSuppliers("ооо \"космол\": белки 3 г; 57 ккал"))
        assertEquals("белки 3 г; 57 ккал ", VkusVillParser.stripSuppliers("белки 3 г; 57 ккал поставщики:ооо \"x\""))
    }

    @Test fun `micro unit in descriptive value or in the name`() {
        assertEquals(Micronutrient.VITAMIN_A to 260.0, VkusVillParser.parseMicro("Витамин A", "260 ретиноловый эквивалент, мкг"))
        assertEquals(Micronutrient.FOLATE to 50.0, VkusVillParser.parseMicro("Витамин B9 (фолиевая кислота), мкг", "50"))
        assertNull(VkusVillParser.parseMicro("Витамин B5 (пантотеновая кислота), мг", "1,533")) // B5 isn't tracked
    }
}
