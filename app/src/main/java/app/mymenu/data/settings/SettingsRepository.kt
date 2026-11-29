package app.mymenu.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.mymenu.data.backup.SettingsDto
import app.mymenu.domain.ActivityLevel
import app.mymenu.domain.BodyProfile
import app.mymenu.domain.Goals
import app.mymenu.domain.WeightGoal
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

// Separate files: "settings" is backed up, "secrets" is excluded (see data_extraction_rules.xml).
private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore("settings")
private val Context.secretsStore: DataStore<Preferences> by preferencesDataStore("secrets")

data class AppSettings(
    val hasApiKey: Boolean,
    val model: String,
    val goals: Goals,
    val body: BodyProfile,
    val activity: ActivityLevel,
    val weightGoal: WeightGoal,
    val backup: BackupConfig = BackupConfig(),
)

/** Where backups go, and how the last one went. */
data class BackupConfig(
    val url: String? = null,
    val hasToken: Boolean = false,
    val lastAt: Long? = null,
    val lastError: String? = null,
) {
    val isConfigured: Boolean get() = !url.isNullOrBlank() && hasToken
}

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val cipher: SecretCipher,
) {
    private val settings = context.settingsStore
    private val secrets = context.secretsStore

    val appSettings: Flow<AppSettings> = combine(settings.data, secrets.data) { s, sec ->
        val defaults = Goals()
        AppSettings(
            hasApiKey = sec[API_KEY] != null,
            model = s[MODEL] ?: DEFAULT_MODEL,
            goals = Goals(
                kcal = s[GOAL_KCAL] ?: defaults.kcal,
                proteinG = s[GOAL_PROTEIN] ?: defaults.proteinG,
                fatG = s[GOAL_FAT] ?: defaults.fatG,
                carbsG = s[GOAL_CARBS] ?: defaults.carbsG,
            ),
            body = BodyProfile(
                heightCm = s[BODY_HEIGHT]?.takeIf { it > 0 },
                birthYear = s[BODY_BIRTH_YEAR],
                male = s[BODY_MALE] ?: true,
                scaleAddress = s[SCALE_ADDRESS],
                scaleName = s[SCALE_NAME],
            ),
            activity = s[ACTIVITY]?.let { name -> ActivityLevel.entries.find { it.name == name } } ?: ActivityLevel.LIGHT,
            weightGoal = s[WEIGHT_GOAL]?.let { name -> WeightGoal.entries.find { it.name == name } } ?: WeightGoal.MAINTAIN,
            backup = BackupConfig(
                url = s[BACKUP_URL],
                hasToken = sec[BACKUP_TOKEN] != null,
                lastAt = s[BACKUP_LAST_AT],
                lastError = s[BACKUP_LAST_ERROR],
            ),
        )
    }

    suspend fun setBodyProfile(heightCm: Double, birthYear: Int, male: Boolean) {
        settings.edit {
            it[BODY_HEIGHT] = heightCm
            it[BODY_BIRTH_YEAR] = birthYear
            it[BODY_MALE] = male
        }
    }

    suspend fun setScale(address: String?, name: String?) {
        settings.edit {
            if (address == null) it.remove(SCALE_ADDRESS) else it[SCALE_ADDRESS] = address
            if (name == null) it.remove(SCALE_NAME) else it[SCALE_NAME] = name
        }
    }

    suspend fun setActivity(level: ActivityLevel) = settings.edit { it[ACTIVITY] = level.name }

    suspend fun setWeightGoal(goal: WeightGoal) = settings.edit { it[WEIGHT_GOAL] = goal.name }

    suspend fun apiKey(): String? = secrets.data.first()[API_KEY]?.let(cipher::decrypt)

    suspend fun setApiKey(key: String?) {
        secrets.edit {
            if (key.isNullOrBlank()) it.remove(API_KEY) else it[API_KEY] = cipher.encrypt(key.trim())
        }
    }

    suspend fun setModel(model: String) {
        settings.edit { it[MODEL] = model.trim() }
    }

    suspend fun setGoals(goals: Goals) {
        settings.edit {
            it[GOAL_KCAL] = goals.kcal
            it[GOAL_PROTEIN] = goals.proteinG
            it[GOAL_FAT] = goals.fatG
            it[GOAL_CARBS] = goals.carbsG
        }
    }

    suspend fun backupToken(): String? = secrets.data.first()[BACKUP_TOKEN]?.let(cipher::decrypt)

    suspend fun setBackupServer(url: String?, token: String?) {
        settings.edit { if (url.isNullOrBlank()) it.remove(BACKUP_URL) else it[BACKUP_URL] = url.trim().trimEnd('/') }
        // A blank token keeps the saved one, so the URL can be edited without re-entering it.
        if (!token.isNullOrBlank()) secrets.edit { it[BACKUP_TOKEN] = cipher.encrypt(token.trim()) }
        if (url.isNullOrBlank()) secrets.edit { it.remove(BACKUP_TOKEN) }
    }

    suspend fun setBackupResult(at: Long?, error: String?) = settings.edit {
        if (at != null) it[BACKUP_LAST_AT] = at
        if (error == null) it.remove(BACKUP_LAST_ERROR) else it[BACKUP_LAST_ERROR] = error
    }

    /** A random id naming this install on the backup server; not part of backups, so a restored phone gets its own. */
    suspend fun deviceId(): String {
        settings.data.first()[DEVICE_ID]?.let { return it }
        val id = java.util.UUID.randomUUID().toString().take(8)
        settings.edit { if (it[DEVICE_ID] == null) it[DEVICE_ID] = id }
        return settings.data.first()[DEVICE_ID] ?: id
    }

    suspend fun exportSettings(): SettingsDto {
        val a = appSettings.first()
        return SettingsDto(
            model = a.model,
            goalKcal = a.goals.kcal, goalProteinG = a.goals.proteinG, goalFatG = a.goals.fatG, goalCarbsG = a.goals.carbsG,
            heightCm = a.body.heightCm, birthYear = a.body.birthYear, male = a.body.male,
            scaleAddress = a.body.scaleAddress, scaleName = a.body.scaleName,
            activity = a.activity.name, weightGoal = a.weightGoal.name,
        )
    }

    suspend fun importSettings(d: SettingsDto) {
        settings.edit {
            it[MODEL] = d.model
            it[GOAL_KCAL] = d.goalKcal
            it[GOAL_PROTEIN] = d.goalProteinG
            it[GOAL_FAT] = d.goalFatG
            it[GOAL_CARBS] = d.goalCarbsG
            if (d.heightCm == null) it.remove(BODY_HEIGHT) else it[BODY_HEIGHT] = d.heightCm
            if (d.birthYear == null) it.remove(BODY_BIRTH_YEAR) else it[BODY_BIRTH_YEAR] = d.birthYear
            it[BODY_MALE] = d.male
            if (d.scaleAddress == null) it.remove(SCALE_ADDRESS) else it[SCALE_ADDRESS] = d.scaleAddress
            if (d.scaleName == null) it.remove(SCALE_NAME) else it[SCALE_NAME] = d.scaleName
            it[ACTIVITY] = d.activity
            it[WEIGHT_GOAL] = d.weightGoal
        }
    }

    companion object {
        /** Vision-capable, ~5 s per photo in testing (gpt-5-mini took ~50 s); changeable in Settings. */
        const val DEFAULT_MODEL = "gpt-5.4-mini"

        private val API_KEY = stringPreferencesKey("openai_api_key")
        private val MODEL = stringPreferencesKey("openai_model")
        private val GOAL_KCAL = intPreferencesKey("goal_kcal")
        private val GOAL_PROTEIN = intPreferencesKey("goal_protein")
        private val GOAL_FAT = intPreferencesKey("goal_fat")
        private val GOAL_CARBS = intPreferencesKey("goal_carbs")
        private val BODY_HEIGHT = doublePreferencesKey("body_height_cm")
        private val BODY_BIRTH_YEAR = intPreferencesKey("body_birth_year")
        private val BODY_MALE = booleanPreferencesKey("body_male")
        private val SCALE_ADDRESS = stringPreferencesKey("scale_address")
        private val SCALE_NAME = stringPreferencesKey("scale_name")
        private val ACTIVITY = stringPreferencesKey("activity_level")
        private val WEIGHT_GOAL = stringPreferencesKey("weight_goal")
        private val BACKUP_URL = stringPreferencesKey("backup_url")
        private val BACKUP_TOKEN = stringPreferencesKey("backup_token")
        private val BACKUP_LAST_AT = longPreferencesKey("backup_last_at")
        private val BACKUP_LAST_ERROR = stringPreferencesKey("backup_last_error")
        private val DEVICE_ID = stringPreferencesKey("device_id")
    }
}
