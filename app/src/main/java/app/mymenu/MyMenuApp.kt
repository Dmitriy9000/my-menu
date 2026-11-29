package app.mymenu

import android.app.Application
import android.app.LocaleManager
import android.os.LocaleList
import app.mymenu.data.backup.BackupWorker
import app.mymenu.data.body.BodyRepository
import app.mymenu.data.settings.SettingsRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MyMenuApp : Application() {
    @Inject lateinit var body: BodyRepository
    @Inject lateinit var settings: SettingsRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // The app is English-only now; drop a per-app language picked back when Russian was offered.
        getSystemService(LocaleManager::class.java)?.let { if (!it.applicationLocales.isEmpty) it.applicationLocales = LocaleList.getEmptyLocaleList() }
        // Picks up My Body data if it was copied in (see BodyRepository.importLegacyIfPresent).
        scope.launch { body.importLegacyIfPresent() }
        scope.launch { BackupWorker.schedule(this@MyMenuApp, settings.appSettings.first().backup.isConfigured) }
    }
}
