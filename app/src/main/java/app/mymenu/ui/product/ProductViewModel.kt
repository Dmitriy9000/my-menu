package app.mymenu.ui.product

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.mymenu.data.profile.ActiveProfile
import app.mymenu.data.db.LogDao
import app.mymenu.data.db.LogEntryEntity
import app.mymenu.data.db.ProductEntity
import app.mymenu.data.products.LookupResult
import app.mymenu.data.products.ProductRepository
import app.mymenu.domain.Meal
import app.mymenu.ui.ProductRoute
import app.mymenu.ui.common.forTime
import app.mymenu.ui.common.entryTimestamp
import app.mymenu.ui.common.pastDayOrNull
import java.time.LocalDate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ProductUiState {
    data object Loading : ProductUiState
    data class Found(
        val product: ProductEntity,
        val gramsText: String,
        val meal: Meal,
        val saving: Boolean = false,
    ) : ProductUiState {
        val grams: Double? = gramsText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it < 10_000 }
        val amount = grams?.let(product.per100g::forGrams)
    }
    data class NotFound(val barcode: String) : ProductUiState
    data class Failed(val barcode: String, val message: String) : ProductUiState
}

@HiltViewModel
class ProductViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val products: ProductRepository,
    private val logDao: LogDao,
    private val profile: ActiveProfile,
) : ViewModel() {

    private val route = savedState.toRoute<ProductRoute>()
    val barcode = route.barcode

    /** The diary day this is logged to; null when it's today (the usual case). */
    val targetDate: LocalDate? = pastDayOrNull(route.epochDay)

    private val _state = MutableStateFlow<ProductUiState>(ProductUiState.Loading)
    val state: StateFlow<ProductUiState> = _state.asStateFlow()

    private val _logged = MutableStateFlow(false)
    val logged: StateFlow<Boolean> = _logged.asStateFlow()

    init { lookup() }

    fun lookup() = viewModelScope.launch {
        _state.value = ProductUiState.Loading
        _state.value = when (val r = products.lookup(barcode)) {
            is LookupResult.Found -> ProductUiState.Found(
                product = r.product,
                gramsText = defaultGrams(r.product).let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() },
                meal = Meal.forTime(),
            )
            is LookupResult.NotFound -> ProductUiState.NotFound(r.barcode)
            is LookupResult.Failed -> ProductUiState.Failed(r.barcode, r.message)
        }
    }

    fun setGrams(text: String) = updateFound { it.copy(gramsText = text.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(6)) }

    fun setMeal(meal: Meal) = updateFound { it.copy(meal = meal) }

    fun addToLog() {
        val s = _state.value as? ProductUiState.Found ?: return
        val grams = s.grams ?: return
        if (s.saving) return
        updateFound { it.copy(saving = true) }
        viewModelScope.launch {
            logDao.insert(
                LogEntryEntity(
                    profileId = profile.id,
                    timestamp = entryTimestamp(route.epochDay),
                    meal = s.meal,
                    productId = s.product.id,
                    name = s.product.name,
                    grams = grams,
                    nutrients = s.product.per100g.forGrams(grams),
                    photoUri = null,
                    source = s.product.source,
                ),
            )
            _logged.value = true
        }
    }

    private fun updateFound(f: (ProductUiState.Found) -> ProductUiState.Found) =
        _state.update { if (it is ProductUiState.Found) f(it) else it }

    /** Small packages are usually eaten whole; otherwise a serving, else 100 g. */
    private fun defaultGrams(p: ProductEntity): Double =
        p.servingSizeG ?: p.packageSizeG?.takeIf { it <= 400 } ?: 100.0
}
