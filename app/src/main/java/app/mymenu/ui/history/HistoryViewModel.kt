package app.mymenu.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.mymenu.data.profile.ActiveProfile
import app.mymenu.data.body.BodyRepository
import app.mymenu.data.db.LogDao
import app.mymenu.data.settings.SettingsRepository
import app.mymenu.domain.BodyMeasurement
import app.mymenu.domain.Goals
import app.mymenu.domain.Micronutrient
import app.mymenu.domain.PeriodStats
import app.mymenu.ui.common.DiaryDate
import app.mymenu.ui.common.startMillis
import app.mymenu.ui.common.toLocalDateTime
import app.mymenu.ui.common.zone
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject

enum class Period { WEEK, MONTH }

data class HistoryUiState(
    val period: Period,
    val start: LocalDate,
    val end: LocalDate,
    val stats: PeriodStats,
    val goals: Goals,
    /** Average % of daily value per logged day, lowest first. */
    val micros: List<Pair<Micronutrient, Double>>,
    /** Weigh-ins in the period, oldest first. */
    val body: List<BodyMeasurement>,
    /** The last weigh-in before the period, as a baseline for change. */
    val bodyBefore: BodyMeasurement?,
    val canGoForward: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    logDao: LogDao,
    profile: ActiveProfile,
    body: BodyRepository,
    settings: SettingsRepository,
    private val diaryDate: DiaryDate,
) : ViewModel() {

    private data class Selection(val period: Period, val anchor: LocalDate)

    private val selection = MutableStateFlow(Selection(Period.WEEK, LocalDate.now(zone)))

    val state: StateFlow<HistoryUiState?> = selection.flatMapLatest { sel ->
        val (start, end) = range(sel)
        combine(
            logDao.observeBetween(profile.id, start.startMillis(), end.plusDays(1).startMillis()),
            body.measurements,
            settings.appSettings,
        ) { entries, measurements, s ->
            val stats = PeriodStats.compute(
                entries.map { it.timestamp.toLocalDateTime().toLocalDate() to it.nutrients },
                start, end, s.goals.kcal,
            )
            val inPeriod = measurements.filter { it.timestamp.toLocalDateTime().toLocalDate() in start..end }.sortedBy { it.timestamp }
            HistoryUiState(
                period = sel.period,
                start = start,
                end = end,
                stats = stats,
                goals = s.goals,
                micros = stats.average.micros
                    .filterValues { it > 0 }
                    .map { (m, v) -> m to v / m.dailyValue * 100 }
                    .sortedBy { it.second },
                body = inPeriod,
                bodyBefore = measurements.firstOrNull { it.timestamp < start.startMillis() },
                canGoForward = end < LocalDate.now(zone),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setPeriod(p: Period) = selection.update { it.copy(period = p) }

    fun shift(direction: Int) = selection.update {
        val next = when (it.period) {
            Period.WEEK -> it.anchor.plusWeeks(direction.toLong())
            Period.MONTH -> it.anchor.plusMonths(direction.toLong())
        }
        it.copy(anchor = minOf(next, LocalDate.now(zone)))
    }

    /** Opens a day in the Diary tab. */
    fun openDay(date: LocalDate) = diaryDate.set(date)

    private fun range(sel: Selection): Pair<LocalDate, LocalDate> = when (sel.period) {
        Period.WEEK -> {
            val first = WeekFields.of(Locale.getDefault()).firstDayOfWeek
            val start = sel.anchor.with(TemporalAdjusters.previousOrSame(first))
            start to start.plusDays(6)
        }
        Period.MONTH -> sel.anchor.withDayOfMonth(1) to sel.anchor.with(TemporalAdjusters.lastDayOfMonth())
    }
}
