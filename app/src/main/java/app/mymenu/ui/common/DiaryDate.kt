package app.mymenu.ui.common

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** The day shown in the Diary tab; shared so History can open a specific day. */
@Singleton
class DiaryDate @Inject constructor() {
    private val _date = MutableStateFlow(LocalDate.now(zone))
    val date: StateFlow<LocalDate> = _date.asStateFlow()

    fun set(date: LocalDate) {
        _date.value = minOf(date, LocalDate.now(zone))
    }
}
