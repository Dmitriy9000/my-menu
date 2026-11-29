package app.mymenu.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import app.mymenu.data.backup.BackupInfo
import app.mymenu.data.backup.BackupRepository
import app.mymenu.data.backup.BackupWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.lifecycle.viewModelScope
import app.mymenu.data.remote.OpenAiClient
import app.mymenu.data.settings.AppSettings
import app.mymenu.data.settings.SettingsRepository
import app.mymenu.data.body.BodyRepository
import app.mymenu.domain.ActivityLevel
import app.mymenu.domain.BodyMeasurement
import app.mymenu.domain.Goals
import app.mymenu.domain.WeightGoal
import kotlinx.coroutines.flow.map
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface KeyTestStatus {
    data object Idle : KeyTestStatus
    data object Running : KeyTestStatus
    data class Ok(val modelCount: Int) : KeyTestStatus
    data class Failed(val message: String) : KeyTestStatus
}

sealed interface BackupMessage {
    data class Saved(val unchanged: Boolean) : BackupMessage
    data object Restored : BackupMessage
    data object NoBackups : BackupMessage
    data class Failed(val message: String) : BackupMessage
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: SettingsRepository,
    private val openAi: OpenAiClient,
    private val backup: BackupRepository,
    body: BodyRepository,
) : ViewModel() {

    private val _backupBusy = MutableStateFlow(false)
    val backupBusy: StateFlow<Boolean> = _backupBusy.asStateFlow()
    private val _backupMessage = MutableStateFlow<BackupMessage?>(null)
    val backupMessage: StateFlow<BackupMessage?> = _backupMessage.asStateFlow()
    /** The backup offered for restore, awaiting confirmation. */
    private val _restoreCandidate = MutableStateFlow<BackupInfo?>(null)
    val restoreCandidate: StateFlow<BackupInfo?> = _restoreCandidate.asStateFlow()

    private fun backupJob(block: suspend () -> BackupMessage?) = viewModelScope.launch {
        if (_backupBusy.value) return@launch
        _backupBusy.value = true
        _backupMessage.value = null
        _backupMessage.value = try {
            block()
        } catch (e: Exception) {
            BackupMessage.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            _backupBusy.value = false
        }
    }

    /** Saves the server and immediately backs up, which doubles as a connection test. */
    fun saveBackupServer(url: String, token: String) = backupJob {
        repo.setBackupServer(url, token)
        BackupWorker.schedule(context, enabled = true)
        BackupMessage.Saved(backup.backUpNow().unchanged)
    }

    fun backUpNow() = backupJob { BackupMessage.Saved(backup.backUpNow().unchanged) }

    fun findBackupToRestore() = backupJob {
        val latest = backup.latestOnServer()
        _restoreCandidate.value = latest
        if (latest == null) BackupMessage.NoBackups else null
    }

    fun cancelRestore() { _restoreCandidate.value = null }

    fun confirmRestore() {
        val id = _restoreCandidate.value?.id ?: return
        _restoreCandidate.value = null
        backupJob {
            backup.restore(id)
            BackupMessage.Restored
        }
    }

    fun removeBackupServer() = viewModelScope.launch {
        repo.setBackupServer(null, null)
        repo.setBackupResult(null, null)
        BackupWorker.schedule(context, enabled = false)
        _backupMessage.value = null
    }

    /** Latest weigh-in, for the goal suggestion. */
    val latestBody: StateFlow<BodyMeasurement?> =
        body.measurements.map { it.firstOrNull() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun saveBodyProfile(heightCm: Double, birthYear: Int, male: Boolean) =
        viewModelScope.launch { repo.setBodyProfile(heightCm, birthYear, male) }

    fun forgetScale() = viewModelScope.launch { repo.setScale(null, null) }
    fun setActivity(level: ActivityLevel) = viewModelScope.launch { repo.setActivity(level) }
    fun setWeightGoal(goal: WeightGoal) = viewModelScope.launch { repo.setWeightGoal(goal) }

    /** Null until DataStore has loaded, so the form doesn't flash defaults. */
    val settings: StateFlow<AppSettings?> =
        repo.appSettings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _models = MutableStateFlow<List<String>>(emptyList())
    val models: StateFlow<List<String>> = _models.asStateFlow()

    private val _keyTest = MutableStateFlow<KeyTestStatus>(KeyTestStatus.Idle)
    val keyTest: StateFlow<KeyTestStatus> = _keyTest.asStateFlow()

    fun saveApiKey(key: String) = viewModelScope.launch {
        repo.setApiKey(key)
        _keyTest.value = KeyTestStatus.Idle
    }

    fun removeApiKey() = viewModelScope.launch {
        repo.setApiKey(null)
        _models.value = emptyList()
        _keyTest.value = KeyTestStatus.Idle
    }

    fun testKey() = viewModelScope.launch {
        val key = repo.apiKey()
        if (key == null) {
            _keyTest.value = KeyTestStatus.Failed("no key")
            return@launch
        }
        _keyTest.value = KeyTestStatus.Running
        _keyTest.value = runCatching { openAi.listModels(key) }.fold(
            onSuccess = { _models.value = it; KeyTestStatus.Ok(it.size) },
            onFailure = { KeyTestStatus.Failed(it.message ?: it.javaClass.simpleName) },
        )
    }

    fun setModel(model: String) = viewModelScope.launch { repo.setModel(model) }

    fun saveGoals(goals: Goals) = viewModelScope.launch { repo.setGoals(goals) }
}
