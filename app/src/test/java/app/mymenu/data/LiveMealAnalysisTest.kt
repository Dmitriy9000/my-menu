package app.mymenu.data

import app.mymenu.data.remote.OpenAiClient
import app.mymenu.domain.total
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Calls the real OpenAI API with the app's prompt and schema. Skipped unless configured:
 *
 *   OPENAI_API_KEY=sk-... MEAL_PHOTOS=/path/a.jpg,/path/b.jpg MEAL_MODELS=gpt-5-mini \
 *     ./gradlew :app:testDebugUnitTest --tests '*LiveMealAnalysisTest' --rerun -i
 *
 * Photos should already be downscaled (~1024 px), as the app does before uploading.
 */
class LiveMealAnalysisTest {
    @Test fun analyzeRealPhotos() = runBlocking {
        val key = System.getenv("OPENAI_API_KEY")
        val photos = System.getenv("MEAL_PHOTOS")?.split(',')?.map(::File)
        assumeTrue("OPENAI_API_KEY / MEAL_PHOTOS not set", !key.isNullOrBlank() && !photos.isNullOrEmpty())
        val models = System.getenv("MEAL_MODELS")?.split(',') ?: listOf("gpt-5-mini")
        val language = System.getenv("MEAL_LANGUAGE") ?: "Russian"

        val http = OkHttpClient.Builder().readTimeout(180, TimeUnit.SECONDS).build()
        val client = OpenAiClient(http, Json { ignoreUnknownKeys = true })
        for (photo in photos!!) for (model in models) {
            val started = System.currentTimeMillis()
            val a = client.analyzeMeal(key!!, model, photo.readBytes(), language, System.getenv("MEAL_HINT"))
            val secs = (System.currentTimeMillis() - started) / 1000.0
            println("=== ${photo.name} · $model · ${secs}s · dish='${a.dishName}' food=${a.isFood}")
            a.items.forEach {
                val n = it.per100g.forGrams(it.grams)
                println("  - ${it.name}: ${it.grams.toInt()} g${it.pieces?.let { p -> " (${p.toInt()} pcs)" } ?: ""}, ${it.confidence} → %.0f kcal P%.1f F%.1f C%.1f | per100 %.0f kcal"
                    .format(n.kcal, n.protein, n.fat, n.carbs, it.per100g.kcal))
                it.alternatives.forEach { a -> println("      or: ${a.name} — %.0f kcal/100g P%.1f F%.1f C%.1f".format(a.kcal, a.protein, a.fat, a.carbs)) }
            }
            val t = a.items.map { it.per100g.forGrams(it.grams) }.total()
            println("  TOTAL %.0f kcal P%.1f F%.1f C%.1f".format(t.kcal, t.protein, t.fat, t.carbs))
            println("  notes: ${a.notes}")
        }
    }
}
