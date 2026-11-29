package app.mymenu.data.backup

import android.content.Context
import android.util.Log
import app.mymenu.BuildConfig
import app.mymenu.data.db.BackupDao
import app.mymenu.data.db.ProfileEntity
import app.mymenu.data.profile.ActiveProfile
import app.mymenu.data.settings.SettingsRepository
import app.mymenu.domain.Profiles
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: BackupDao,
    private val settings: SettingsRepository,
    private val client: BackupClient,
    private val profile: ActiveProfile,
) {
    private val lock = Mutex()

    /** Encoder for snapshots: every field written, in declaration order, so equal data gives equal bytes. */
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    suspend fun snapshot(): Snapshot = Snapshot(
        appVersion = BuildConfig.VERSION_NAME,
        // Settings are stored for the active profile only, until profiles get their own settings.
        profiles = dao.profiles().map { it.toDto(if (it.id == profile.id) settings.exportSettings() else null) },
        products = dao.products().map { it.toDto() },
        logEntries = dao.logEntries().map { it.toDto() },
        bodyMeasurements = dao.bodyMeasurements().map { it.toDto() },
    )

    /** Uploads the current data; records the outcome for the Settings screen. Throws on failure. */
    suspend fun backUpNow(): UploadResult = lock.withLock {
        val (url, token) = server()
        try {
            val result = client.upload(url, token, settings.deviceId(), json.encodeToString(Snapshot.serializer(), snapshot()))
            settings.setBackupResult(System.currentTimeMillis(), null)
            Log.i(TAG, "backup ${result.id} ${if (result.unchanged) "unchanged" else "saved"}")
            result
        } catch (e: Exception) {
            settings.setBackupResult(null, e.message ?: e.javaClass.simpleName)
            throw e
        }
    }

    suspend fun latestOnServer(): BackupInfo? {
        val (url, token) = server()
        return client.latestInfo(url, token)
    }

    /** Replaces everything on this phone with backup [id]. Photos that are still on the phone stay linked. */
    suspend fun restore(id: Long) = lock.withLock {
        val (url, token) = server()
        val snapshot = json.decodeFromString(Snapshot.serializer(), client.download(url, token, id))
        if (snapshot.format > Snapshot.FORMAT) throw BackupException(null, "backup is from a newer app version")
        val photos = File(context.filesDir, "photos")
        val log = snapshot.logEntries.map { e -> e.toEntity { name -> File(photos, name).takeIf { it.exists() }?.path } }
        val body = snapshot.bodyMeasurements.map { it.toEntity() }
        // Format 1 has no profiles; also make sure every profile the data refers to exists.
        val profiles = snapshot.profiles.map { it.toEntity() }.associateBy { it.id }.toMutableMap()
        (log.map { it.profileId } + body.map { it.profileId } + profile.id).distinct().forEach { id ->
            profiles.getOrPut(id) { ProfileEntity(id, if (id == Profiles.DEFAULT_ID) "Me" else "Profile $id", System.currentTimeMillis()) }
        }
        dao.replaceAll(
            profiles = profiles.values.sortedBy { it.id },
            products = snapshot.products.map { it.toEntity() },
            log = log,
            body = body,
        )
        (snapshot.profiles.find { it.id == profile.id }?.settings ?: snapshot.settings)?.let { settings.importSettings(it) }
        Log.i(TAG, "restored backup $id: ${snapshot.logEntries.size} entries, ${snapshot.bodyMeasurements.size} measurements")
    }

    private suspend fun server(): Pair<String, String> {
        val url = settings.appSettings.first().backup.url
        val token = settings.backupToken()
        if (url.isNullOrBlank() || token.isNullOrBlank()) throw BackupException(null, "backup server isn't set up")
        return url to token
    }

    private companion object {
        const val TAG = "Backup"
    }
}
