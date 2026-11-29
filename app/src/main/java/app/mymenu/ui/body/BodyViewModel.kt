package app.mymenu.ui.body

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.mymenu.data.body.BodyRepository
import app.mymenu.data.scale.H20ScaleClient
import app.mymenu.data.scale.ScaleState
import app.mymenu.data.scale.UserParams
import app.mymenu.data.settings.AppSettings
import app.mymenu.data.settings.SettingsRepository
import app.mymenu.domain.BodyMeasurement
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Year
import javax.inject.Inject

@HiltViewModel
class BodyViewModel @Inject constructor(
    app: Application,
    private val body: BodyRepository,
    private val settings: SettingsRepository,
    private val scale: H20ScaleClient,
) : AndroidViewModel(app) {

    val measurements: StateFlow<List<BodyMeasurement>?> =
        body.measurements.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val appSettings: StateFlow<AppSettings?> =
        settings.appSettings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val scaleState: StateFlow<ScaleState> = scale.state
    val isBluetoothOn: Boolean get() = scale.isBluetoothOn

    private var lastSaved: ScaleState.Done? = null

    init {
        viewModelScope.launch {
            scale.state.collect { s ->
                if (s is ScaleState.Done && s !== lastSaved) {
                    lastSaved = s
                    body.addScaleResult(s.result)
                    // Remember the first scale found, so other scales nearby are ignored next time.
                    val profile = settings.appSettings.first().body
                    if (s.address != null && profile.scaleAddress == null) settings.setScale(s.address, s.name)
                }
            }
        }
    }

    fun startMeasurement() = viewModelScope.launch {
        val p = settings.appSettings.first().body
        scale.start(
            UserParams(
                male = p.male,
                age = p.age(Year.now().value) ?: 30,
                heightCm = p.heightCm ?: 170.0,
                knownAddress = p.scaleAddress,
            ),
        )
    }

    fun cancelMeasurement() = scale.cancel()
    fun simulate() = scale.simulate()
    fun delete(m: BodyMeasurement) = viewModelScope.launch { body.delete(m) }

    fun exportCsv(uri: Uri) = viewModelScope.launch {
        val csv = body.toCsv(settings.appSettings.first().body.heightCm)
        withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) }
        }
    }
}
