package app.mymenu.ui.diary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.mymenu.data.profile.ActiveProfile
import app.mymenu.data.db.LogDao
import app.mymenu.data.db.LogEntryEntity
import app.mymenu.data.settings.SettingsRepository
import app.mymenu.domain.Goals
import app.mymenu.domain.Meal
import app.mymenu.domain.Nutrients
import app.mymenu.domain.total
import app.mymenu.ui.common.DiaryDate
import app.mymenu.ui.common.startMillis
import app.mymenu.ui.common.zone
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import app.mymenu.ui.common.toLocalDateTime
import app.mymenu.ui.common.toMillis
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

data class DiaryUiState(
    val date: LocalDate = LocalDate.now(zone),
    val goals: Goals = Goals(),
    /** Only meals that have entries, in breakfast → snack order. */
    val meals: List<Pair<Meal, List<LogEntryEntity>>> = emptyList(),
    val total: Nutrients = Nutrients.ZERO,
    val loaded: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DiaryViewModel @Inject constructor(
    private val diaryDate: DiaryDate,
    private val logDao: LogDao,
    private val profile: ActiveProfile,
    settings: SettingsRepository,
) : ViewModel() {

    val state: StateFlow<DiaryUiState> = combine(
        settings.appSettings,
        diaryDate.date.flatMapLatest { date ->
            logDao.observeBetween(profile.id, date.startMillis(), date.plusDays(1).startMillis()).map { date to it }
        },
    ) { s, (date, entries) ->
        DiaryUiState(
            date = date,
            goals = s.goals,
            meals = Meal.entries.mapNotNull { meal -> entries.filter { it.meal == meal }.takeIf { it.isNotEmpty() }?.let { meal to it } },
            total = entries.map { it.nutrients }.total(),
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DiaryUiState())

    fun setDate(date: LocalDate) {
        clearSelection()
        diaryDate.set(date)
    }

    fun shiftDay(days: Long) = setDate(diaryDate.date.value.plusDays(days))

    // ---- Selecting entries to copy

    private val _selected = MutableStateFlow<Set<Long>>(emptySet())
    val selected: StateFlow<Set<Long>> = _selected.asStateFlow()

    private val _copied = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    /** Emits the number of entries copied, for a confirmation message. */
    val copied: SharedFlow<Int> = _copied.asSharedFlow()

    fun toggle(id: Long) = _selected.update { if (id in it) it - id else it + id }

    /** Selects a whole meal, or deselects it if it's already fully selected. */
    fun toggleAll(ids: List<Long>) = _selected.update { if (it.containsAll(ids)) it - ids.toSet() else it + ids }

    fun clearSelection() { _selected.value = emptySet() }

    /** Copies the selected entries to today, keeping each one's meal and time of day, then shows today. */
    fun copySelectedToToday() = viewModelScope.launch {
        val entries = logDao.byIds(_selected.value).sortedBy { it.timestamp }
        if (entries.isEmpty()) return@launch
        val today = LocalDate.now(zone)
        logDao.insertAll(
            entries.map { e ->
                e.copy(id = 0, timestamp = LocalDateTime.of(today, e.timestamp.toLocalDateTime().toLocalTime()).toMillis())
            },
        )
        clearSelection()
        diaryDate.set(today)
        _copied.emit(entries.size)
    }
}
