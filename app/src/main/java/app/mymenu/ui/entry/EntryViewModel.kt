package app.mymenu.ui.entry

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.mymenu.data.db.LogDao
import app.mymenu.data.db.LogEntryEntity
import app.mymenu.data.photos.PhotoStore
import app.mymenu.domain.Meal
import app.mymenu.ui.EntryRoute
import app.mymenu.ui.common.toLocalDateTime
import app.mymenu.ui.common.toMillis
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import javax.inject.Inject

data class EntryForm(
    val original: LogEntryEntity,
    val name: String,
    val gramsText: String,
    val meal: Meal,
    val date: LocalDate,
    val time: LocalTime,
) {
    val grams: Double? = gramsText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it < 10_000 }

    /** Nutrients are scaled from the logged snapshot, which also works for AI/manual entries without a product. */
    val nutrients = grams?.let { original.nutrients.scaled(it / original.grams) }

    val valid = grams != null && name.isNotBlank()
}

sealed interface EntryUiState {
    data object Loading : EntryUiState
    data object Missing : EntryUiState
    data class Editing(val form: EntryForm) : EntryUiState
}

@HiltViewModel
class EntryViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val logDao: LogDao,
    private val photos: PhotoStore,
) : ViewModel() {

    private val id = savedState.toRoute<EntryRoute>().id

    private val _state = MutableStateFlow<EntryUiState>(EntryUiState.Loading)
    val state: StateFlow<EntryUiState> = _state.asStateFlow()

    /** Set after save or delete; the screen then navigates back. */
    private val _done = MutableStateFlow(false)
    val done: StateFlow<Boolean> = _done.asStateFlow()

    init {
        viewModelScope.launch {
            val e = logDao.byId(id)
            _state.value = if (e == null) EntryUiState.Missing else {
                val at = e.timestamp.toLocalDateTime()
                EntryUiState.Editing(
                    EntryForm(
                        original = e,
                        name = e.name,
                        gramsText = e.grams.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() },
                        meal = e.meal,
                        date = at.toLocalDate(),
                        time = at.toLocalTime().withSecond(0).withNano(0),
                    ),
                )
            }
        }
    }

    fun setName(v: String) = edit { it.copy(name = v) }
    fun setGrams(v: String) = edit { it.copy(gramsText = v.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(6)) }
    fun setMeal(v: Meal) = edit { it.copy(meal = v) }
    fun setDate(v: LocalDate) = edit { it.copy(date = v) }
    fun setTime(v: LocalTime) = edit { it.copy(time = v) }

    fun save() {
        val f = (_state.value as? EntryUiState.Editing)?.form ?: return
        if (!f.valid) return
        viewModelScope.launch {
            logDao.update(
                f.original.copy(
                    name = f.name.trim(),
                    grams = f.grams!!,
                    nutrients = f.nutrients!!,
                    meal = f.meal,
                    timestamp = LocalDateTime.of(f.date, f.time).toMillis(),
                ),
            )
            _done.value = true
        }
    }

    fun delete() {
        val f = (_state.value as? EntryUiState.Editing)?.form ?: return
        viewModelScope.launch {
            logDao.delete(f.original)
            f.original.photoUri?.let { if (logDao.countWithPhoto(it) == 0) photos.delete(it) }
            _done.value = true
        }
    }

    private fun edit(f: (EntryForm) -> EntryForm) =
        _state.update { if (it is EntryUiState.Editing) it.copy(form = f(it.form)) else it }
}
