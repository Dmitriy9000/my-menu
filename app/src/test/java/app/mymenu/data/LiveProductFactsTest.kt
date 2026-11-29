package app.mymenu.data

import app.mymenu.data.remote.OpenAiClient
import app.mymenu.domain.ProductFacts
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Real-API check of label reading and by-name estimates. Skipped unless configured:
 *
 *   OPENAI_API_KEY=sk-... LABEL_PHOTOS=/path/label.jpg FOOD_NAMES="овсянка на молоке;борщ" \
 *     ./gradlew :app:testDebugUnitTest --tests '*LiveProductFactsTest' --rerun -i
 */
class LiveProductFactsTest {
    @Test fun labelsAndNames() = runBlocking<Unit> {
        val key = System.getenv("OPENAI_API_KEY")
        assumeTrue("OPENAI_API_KEY not set", !key.isNullOrBlank())
        val model = System.getenv("MEAL_MODELS")?.split(',')?.first() ?: "gpt-5.4-mini"
        val client = OpenAiClient(
            OkHttpClient.Builder().readTimeout(180, TimeUnit.SECONDS).build(),
            Json { ignoreUnknownKeys = true },
        )
        System.getenv("LABEL_PHOTOS")?.split(',')?.map(::File)?.forEach { photo ->
            val t = System.currentTimeMillis()
            report("label ${photo.name}", t, client.readLabel(key!!, model, photo.readBytes(), "Russian"))
        }
        System.getenv("FOOD_NAMES")?.split(';')?.forEach { name ->
            val t = System.currentTimeMillis()
            report("name '$name'", t, client.estimateByName(key!!, model, name, "Russian"))
        }
    }

    private fun report(what: String, started: Long, f: ProductFacts) {
        val n = f.per100g
        println("=== $what · ${(System.currentTimeMillis() - started) / 1000.0}s · found=${f.found}")
        println("  name='${f.name}' brand=${f.brand} package=${f.packageG} serving=${f.servingG}")
        println("  per100: %.1f kcal P%.1f F%.1f C%.1f sugar=%s fiber=%s satfat=%s salt=%s".format(
            n.kcal, n.protein, n.fat, n.carbs, n.sugar, n.fiber, n.saturatedFat, n.salt))
        println("  micros: ${n.micros}")
        println("  notes: ${f.notes}")
    }
}
