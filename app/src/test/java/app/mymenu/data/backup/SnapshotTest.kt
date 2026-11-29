package app.mymenu.data.backup

import app.mymenu.data.db.BodyMeasurementEntity
import app.mymenu.data.db.LogEntryEntity
import app.mymenu.data.db.ProductEntity
import app.mymenu.domain.BodySource
import app.mymenu.domain.Meal
import app.mymenu.domain.Micronutrient
import app.mymenu.domain.Nutrients
import app.mymenu.domain.ProductSource
import app.mymenu.domain.Profiles
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SnapshotTest {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val n = Nutrients(157.1, 12.7, 11.5, 0.7, micros = mapOf(Micronutrient.SELENIUM to 30.7, Micronutrient.VITAMIN_A to 260.0))

    private val product = ProductEntity(7, "4607", "Eggs", "VkusVill", ProductSource.VKUSVILL, null, 550.0, n, null, 1L, "{}")
    private val entry = LogEntryEntity(3, 2, 1_700_000_100_000, Meal.DINNER, 7, "Eggs", 225.0, n.scaled(2.25), "/data/user/0/app.mymenu/files/photos/meal_1.jpg", ProductSource.VKUSVILL)
    private val body = BodyMeasurementEntity(2, 1_700_000_000_000, 78.5, mapOf("WT" to 78.5, "PBF" to 21.0), BodySource.SCALE, "G52", null)

    @Test
    fun `entities survive a round trip`() {
        assertEquals(product, product.toDto().toEntity())
        assertEquals(body, body.toDto().toEntity())
        // The photo is kept by name and relinked only if that file exists on the phone.
        assertEquals(entry, entry.toDto().toEntity { "/data/user/0/app.mymenu/files/photos/$it" })
        assertNull(entry.toDto().toEntity { null }.photoUri)
        assertEquals("meal_1.jpg", entry.toDto().photo)
    }

    @Test
    fun `equal data encodes to equal bytes whatever the map order`() {
        val reordered = body.copy(values = mapOf("PBF" to 21.0, "WT" to 78.5))
        val micros = n.copy(micros = n.micros.entries.reversed().associate { it.key to it.value })
        fun encode(b: BodyMeasurementEntity, nut: Nutrients) = json.encodeToString(
            Snapshot.serializer(),
            Snapshot(
                appVersion = "1", profiles = listOf(ProfileDto(1, "Me", 0, SettingsDto("m", 1, 2, 3, 4))),
                products = listOf(product.copy(per100g = nut).toDto()), logEntries = emptyList(), bodyMeasurements = listOf(b.toDto()),
            ),
        )
        assertEquals(encode(body, n), encode(reordered, micros))
    }

    @Test
    fun `unknown enum values and micros from a newer app are tolerated`() {
        val dto = entry.toDto().copy(meal = "BRUNCH", source = "NEW_SOURCE",
            nutrients = entry.nutrients.toDto().copy(micros = mapOf("UNOBTAINIUM" to 1.0, "SELENIUM" to 2.0)))
        val back = dto.toEntity { null }
        assertEquals(Meal.SNACK, back.meal)
        assertEquals(ProductSource.MANUAL, back.source)
        assertEquals(mapOf(Micronutrient.SELENIUM to 2.0), back.nutrients.micros)
    }

    @Test
    fun `format 1 backups load with everything in the default profile`() {
        val v1 = """
            {"format":1,"appVersion":"0.1.0",
             "settings":{"model":"gpt","goalKcal":2000,"goalProteinG":150,"goalFatG":70,"goalCarbsG":200},
             "products":[],
             "logEntries":[{"id":5,"timestamp":1,"meal":"DINNER","name":"Eggs","grams":225.0,
               "nutrients":{"kcal":353.0,"protein":28.0,"fat":25.0,"carbs":1.5},"source":"VKUSVILL"}],
             "bodyMeasurements":[{"timestamp":2,"weight":78.5,"values":{"WT":78.5},"source":"SCALE"}]}
        """.trimIndent()
        val snap = json.decodeFromString(Snapshot.serializer(), v1)
        assertEquals(Profiles.DEFAULT_ID, snap.logEntries.single().toEntity { null }.profileId)
        assertEquals(Profiles.DEFAULT_ID, snap.bodyMeasurements.single().toEntity().profileId)
        assertEquals(2000, snap.settings?.goalKcal)
        assertEquals(emptyList<ProfileDto>(), snap.profiles)
    }

    @Test
    fun `profile ids are kept`() {
        assertEquals(2L, entry.toDto().profileId)
        assertEquals(2L, body.toDto().toEntity().profileId)
    }
}
