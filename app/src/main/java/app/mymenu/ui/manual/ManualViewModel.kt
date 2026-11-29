package app.mymenu.ui.manual

import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.mymenu.data.profile.ActiveProfile
import app.mymenu.data.db.LogDao
import app.mymenu.data.db.LogEntryEntity
import app.mymenu.data.db.ProductEntity
import app.mymenu.data.photos.PhotoStore
import app.mymenu.data.products.ProductRepository
import app.mymenu.data.remote.OpenAiClient
import app.mymenu.data.settings.SettingsRepository
import app.mymenu.domain.FoodSearch
import app.mymenu.domain.FoodSuggestion
import app.mymenu.domain.Meal
import app.mymenu.domain.ProductFacts
import app.mymenu.domain.ProductSource
import app.mymenu.ui.ManualRoute
import app.mymenu.ui.common.entryTimestamp
import app.mymenu.ui.common.forTime
import app.mymenu.ui.common.pastDayOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import javax.inject.Inject

sealed interface AiStatus {
    data object Idle : AiStatus
    data object Working : AiStatus
    data object NeedsKey : AiStatus
    data object NothingFound : AiStatus
    data class Done(val notes: String) : AiStatus
    data class Failed(val message: String) : AiStatus
}

@HiltViewModel
class ManualViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val products: ProductRepository,
    private val logDao: LogDao,
    private val profile: ActiveProfile,
    private val settings: SettingsRepository,
    private val openAi: OpenAiClient,
    val photos: PhotoStore,
) : ViewModel() {

    private val route = savedState.toRoute<ManualRoute>()
    val targetDate = pastDayOrNull(route.epochDay)
    val editing = route.productId != 0L

    private val _form = MutableStateFlow(
        ManualForm(values = mapOf(Field.GRAMS to "100"), meal = Meal.forTime(), barcode = route.barcode),
    )
    val form: StateFlow<ManualForm> = _form.asStateFlow()

    private val _ai = MutableStateFlow<AiStatus>(AiStatus.Idle)
    val ai: StateFlow<AiStatus> = _ai.asStateFlow()

    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved.asStateFlow()

    /** Past foods for type-ahead; loaded once per screen. */
    private val candidates = MutableStateFlow<List<FoodSuggestion>>(emptyList())

    /** Name of the suggestion just picked, so the list hides until the user types again. */
    private val pickedName = MutableStateFlow<String?>(null)

    val suggestions: StateFlow<List<FoodSuggestion>> =
        combine(_form, candidates, pickedName) { f, all, picked ->
            val name = f[Field.NAME]
            if (editing || name == picked) emptyList() else FoodSearch.rank(name, all)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        if (editing) {
            viewModelScope.launch { products.byId(route.productId)?.let(::prefill) }
        } else {
            viewModelScope.launch { candidates.value = products.suggestionCandidates(logDao, profile.id) }
        }
    }

    /** Fills the form from something eaten before; the amount defaults to last time's. */
    fun pick(s: FoodSuggestion) = viewModelScope.launch {
        val product = s.productId?.let { products.byId(it) }
        if (product != null) {
            prefill(product)
        } else {
            val n = s.per100g
            _form.update {
                it.copy(
                    values = it.values + mapOf(
                        Field.NAME to s.name,
                        Field.KCAL to text(n.kcal),
                        Field.PROTEIN to text(n.protein),
                        Field.FAT to text(n.fat),
                        Field.CARBS to text(n.carbs),
                        Field.SUGAR to text(n.sugar),
                        Field.FIBER to text(n.fiber),
                        Field.SATURATED_FAT to text(n.saturatedFat),
                        Field.SALT to text(n.salt),
                    ),
                    micros = n.micros,
                    productId = 0,
                )
            }
        }
        s.lastGrams?.let { g -> _form.update { it.with(Field.GRAMS, text(Math.round(g).toDouble())) } }
        pickedName.value = _form.value[Field.NAME]
    }

    private fun prefill(p: ProductEntity) {
        val n = p.per100g
        _form.update {
            it.copy(
                values = mapOf(
                    Field.NAME to p.name,
                    Field.BRAND to p.brand.orEmpty(),
                    Field.KCAL to text(n.kcal),
                    Field.PROTEIN to text(n.protein),
                    Field.FAT to text(n.fat),
                    Field.CARBS to text(n.carbs),
                    Field.SUGAR to text(n.sugar),
                    Field.FIBER to text(n.fiber),
                    Field.SATURATED_FAT to text(n.saturatedFat),
                    Field.SALT to text(n.salt),
                    Field.PACKAGE_G to text(p.packageSizeG),
                    Field.SERVING_G to text(p.servingSizeG),
                    Field.GRAMS to text(p.servingSizeG ?: p.packageSizeG?.takeIf { g -> g <= 400 } ?: 100.0),
                ),
                micros = n.micros,
                barcode = p.barcode,
                productId = p.id,
                imageUrl = p.imageUrl,
            )
        }
    }

    fun set(field: Field, text: String) = _form.update { it.with(field, text) }
    fun setMeal(meal: Meal) = _form.update { it.copy(meal = meal) }

    /** A photo just taken by the system camera into [path]. */
    fun readLabel(path: String) = runAi(deleteAfter = path) { key, model ->
        openAi.readLabel(key, model, photos.forUpload(path), language())
    }

    fun readLabel(uri: Uri) = viewModelScope.launch {
        val file = runCatching { photos.import(uri) }.getOrNull() ?: return@launch
        readLabel(file.absolutePath)
    }

    fun fillByName() {
        val name = _form.value[Field.NAME].trim()
        if (name.isEmpty()) return
        runAi { key, model -> openAi.estimateByName(key, model, name, language()) }
    }

    private fun runAi(deleteAfter: String? = null, call: suspend (key: String, model: String) -> ProductFacts) {
        if (_ai.value == AiStatus.Working) return
        viewModelScope.launch {
            _ai.value = AiStatus.Working
            val key = settings.apiKey()
            if (key == null) {
                _ai.value = AiStatus.NeedsKey
                deleteAfter?.let(photos::delete)
                return@launch
            }
            _ai.value = try {
                val facts = call(key, settings.appSettings.first().model)
                if (!facts.found) AiStatus.NothingFound else {
                    apply(facts)
                    AiStatus.Done(facts.notes)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ManualEntry", "AI fill failed", e)
                AiStatus.Failed(e.message ?: e.javaClass.simpleName)
            } finally {
                // Label photos are only needed for reading.
                deleteAfter?.let(photos::delete)
            }
        }
    }

    /** Fills nutrient fields from the result; keeps a name or brand the user already typed. */
    private fun apply(f: ProductFacts) = _form.update { form ->
        val n = f.per100g
        var v = form.values + mapOf(
            Field.KCAL to text(n.kcal),
            Field.PROTEIN to text(n.protein),
            Field.FAT to text(n.fat),
            Field.CARBS to text(n.carbs),
            Field.SUGAR to text(n.sugar),
            Field.FIBER to text(n.fiber),
            Field.SATURATED_FAT to text(n.saturatedFat),
            Field.SALT to text(n.salt),
        )
        if (form[Field.NAME].isBlank() && f.name.isNotBlank()) v = v + (Field.NAME to f.name)
        if (form[Field.BRAND].isBlank() && f.brand != null) v = v + (Field.BRAND to f.brand)
        f.packageG?.let { v = v + (Field.PACKAGE_G to text(it)) }
        f.servingG?.let { v = v + (Field.SERVING_G to text(it)) }
        // Suggest a serving as the amount if the user hasn't changed the default.
        if (form[Field.GRAMS] == "100") (f.servingG ?: f.packageG?.takeIf { it <= 400 })?.let { v = v + (Field.GRAMS to text(it)) }
        form.copy(values = v, micros = n.micros)
    }

    fun save() {
        val f = _form.value
        if (!f.valid || _saved.value) return
        viewModelScope.launch {
            val candidate = ProductEntity(
                    id = f.productId,
                    barcode = f.barcode,
                    name = f[Field.NAME].trim(),
                    brand = f[Field.BRAND].trim().ifEmpty { null },
                    source = ProductSource.MANUAL,
                    servingSizeG = f.servingG,
                    packageSizeG = f.packageG,
                    per100g = f.per100g,
                    imageUrl = f.imageUrl,
                    fetchedAt = 0,
                    rawJson = null,
                )
            // A product picked from history and logged unchanged keeps its source (and refresh), so it isn't re-saved.
            val existing = f.productId.takeIf { it != 0L }?.let { products.byId(it) }
            val product = if (existing != null && existing.sameValuesAs(candidate)) existing else products.saveManual(candidate)
            logDao.insert(
                LogEntryEntity(
                    profileId = profile.id,
                    timestamp = entryTimestamp(route.epochDay),
                    meal = f.meal,
                    productId = product.id,
                    name = product.name,
                    grams = f.grams!!,
                    nutrients = f.amount!!,
                    photoUri = null,
                    source = product.source,
                ),
            )
            _saved.value = true
        }
    }

    fun newPhotoFile(): File = photos.newFile()

    /** The form rounds to 2 decimals, so values within 0.01 count as unchanged. */
    private fun ProductEntity.sameValuesAs(o: ProductEntity): Boolean {
        fun near(a: Double?, b: Double?) = (a == null && b == null) || (a != null && b != null && kotlin.math.abs(a - b) < 0.01)
        val n = per100g
        val m = o.per100g
        return name == o.name && brand == o.brand &&
            near(n.kcal, m.kcal) && near(n.protein, m.protein) && near(n.fat, m.fat) && near(n.carbs, m.carbs) &&
            near(n.sugar, m.sugar) && near(n.fiber, m.fiber) && near(n.saturatedFat, m.saturatedFat) && near(n.salt, m.salt) &&
            near(servingSizeG, o.servingSizeG) && near(packageSizeG, o.packageSizeG)
    }

    /** The app is English-only, so AI names and notes are in English too. */
    private fun language() = "English"

    private fun text(v: Double?): String = when {
        v == null -> ""
        v % 1.0 == 0.0 -> v.toLong().toString()
        else -> "%.2f".format(Locale.US, v).trimEnd('0').trimEnd('.')
    }
}
