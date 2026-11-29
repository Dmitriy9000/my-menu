package app.mymenu.ui.meal

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.mymenu.data.profile.ActiveProfile
import app.mymenu.data.db.LogDao
import app.mymenu.data.db.LogEntryEntity
import app.mymenu.data.photos.PhotoStore
import app.mymenu.data.remote.OpenAiClient
import app.mymenu.data.settings.SettingsRepository
import app.mymenu.domain.Confidence
import app.mymenu.domain.Meal
import app.mymenu.domain.Nutrients
import app.mymenu.domain.ProductSource
import app.mymenu.domain.total
import app.mymenu.ui.MealRoute
import app.mymenu.ui.common.entryTimestamp
import app.mymenu.ui.common.forTime
import app.mymenu.ui.common.pastDayOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class EditableItem(
    val id: Int,
    val name: String,
    val gramsText: String,
    val confidence: Confidence,
    val per100g: Nutrients,
    /** Readings to choose from (name, per 100 g); the first is the model's main guess. */
    val options: List<Pair<String, Nutrients>> = listOf(name to per100g),
    val selectedOption: Int = 0,
    val piecesText: String = "",
    /** Grams per piece as estimated, so changing the count rescales the amount. */
    val gramsPerPiece: Double? = null,
) {
    val grams: Double? = gramsText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it < 10_000 }
    val amount: Nutrients? = grams?.let(per100g::forGrams)
}

sealed interface MealUiState {
    data object Analyzing : MealUiState
    data object NeedsKey : MealUiState
    data class Failed(val message: String) : MealUiState
    data class NotFood(val notes: String) : MealUiState
    data class Ready(
        val dishName: String,
        val items: List<EditableItem>,
        val notes: String,
        val meal: Meal,
        val saving: Boolean = false,
    ) : MealUiState {
        val total: Nutrients = items.mapNotNull { it.amount }.total()
        val canSave = items.isNotEmpty() && items.all { it.grams != null && it.name.isNotBlank() } && !saving
    }
}

@HiltViewModel
class MealViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val settings: SettingsRepository,
    private val openAi: OpenAiClient,
    private val photos: PhotoStore,
    private val logDao: LogDao,
    private val profile: ActiveProfile,
) : ViewModel() {

    private val route = savedState.toRoute<MealRoute>()
    val photoPath = route.photoPath
    val targetDate = pastDayOrNull(route.epochDay)

    private val _state = MutableStateFlow<MealUiState>(MealUiState.Analyzing)
    val state: StateFlow<MealUiState> = _state.asStateFlow()

    val hint = MutableStateFlow("")

    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved.asStateFlow()

    private var job: Job? = null

    init { analyze() }

    fun analyze() {
        job?.cancel()
        // Keep the user's meal choice across re-analysis.
        val meal = (_state.value as? MealUiState.Ready)?.meal ?: Meal.forTime()
        job = viewModelScope.launch {
            _state.value = MealUiState.Analyzing
            val key = settings.apiKey()
            if (key == null) {
                _state.value = MealUiState.NeedsKey
                return@launch
            }
            _state.value = try {
                val model = settings.appSettings.first().model
                val jpeg = photos.forUpload(photoPath)
                val result = openAi.analyzeMeal(key, model, jpeg, languageName(), hint.value.takeIf(String::isNotBlank))
                when {
                    !result.isFood || result.items.isEmpty() -> MealUiState.NotFood(result.notes)
                    else -> MealUiState.Ready(
                        dishName = result.dishName,
                        items = result.items.mapIndexed { i, it ->
                            EditableItem(
                                id = i,
                                name = it.name,
                                gramsText = formatGrams(it.grams),
                                confidence = it.confidence,
                                per100g = it.per100g,
                                options = it.options,
                                piecesText = it.pieces?.let { p -> formatGrams(p) }.orEmpty(),
                                gramsPerPiece = it.pieces?.let { p -> it.grams / p },
                            )
                        },
                        notes = result.notes,
                        meal = meal,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("MealAnalysis", "analysis failed", e)
                MealUiState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun setItemName(id: Int, name: String) = editItem(id) { it.copy(name = name) }
    fun setItemGrams(id: Int, text: String) =
        editItem(id) { it.copy(gramsText = text.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(6)) }
    fun selectOption(id: Int, index: Int) = editItem(id) { item ->
        item.options.getOrNull(index)?.let { (name, n) -> item.copy(selectedOption = index, name = name, per100g = n) } ?: item
    }

    /** Changing the count of pieces (eggs, slices) rescales the grams. */
    fun setItemPieces(id: Int, text: String) = editItem(id) { item ->
        val clean = text.filter(Char::isDigit).take(3)
        val pieces = clean.toIntOrNull()?.takeIf { it > 0 }
        val grams = if (pieces != null && item.gramsPerPiece != null) formatGrams(item.gramsPerPiece * pieces) else item.gramsText
        item.copy(piecesText = clean, gramsText = grams)
    }

    fun removeItem(id: Int) = updateReady { r -> r.copy(items = r.items.filterNot { it.id == id }) }
    fun setMeal(meal: Meal) = updateReady { it.copy(meal = meal) }

    fun save() {
        val r = _state.value as? MealUiState.Ready ?: return
        if (!r.canSave) return
        updateReady { it.copy(saving = true) }
        viewModelScope.launch {
            val timestamp = entryTimestamp(route.epochDay)
            r.items.forEach { item ->
                logDao.insert(
                    LogEntryEntity(
                        profileId = profile.id,
                        timestamp = timestamp,
                        meal = r.meal,
                        productId = null,
                        name = item.name.trim(),
                        grams = item.grams!!,
                        nutrients = item.amount!!,
                        photoUri = photoPath,
                        source = ProductSource.LLM,
                    ),
                )
            }
            _saved.value = true
        }
    }

    /** An unsaved photo isn't referenced by anything; don't leave it behind. */
    override fun onCleared() {
        if (!_saved.value) photos.delete(photoPath)
    }

    private fun editItem(id: Int, f: (EditableItem) -> EditableItem) =
        updateReady { r -> r.copy(items = r.items.map { if (it.id == id) f(it) else it }) }

    private fun updateReady(f: (MealUiState.Ready) -> MealUiState.Ready) =
        _state.update { if (it is MealUiState.Ready) f(it) else it }

    private fun formatGrams(g: Double) = Math.round(g).toString()

    /** The app is English-only, so the model writes names in English. */
    private fun languageName(): String = "English"
}
