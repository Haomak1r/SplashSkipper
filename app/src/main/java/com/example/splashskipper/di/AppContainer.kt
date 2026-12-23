package com.example.splashskipper.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.example.splashskipper.data.AppIconLoader
import com.example.splashskipper.data.AppListRepository
import com.example.splashskipper.data.RecordsRepository
import com.example.splashskipper.data.SettingsRepository
import com.example.splashskipper.rules.RuleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Manual dependency container shared by the UI and the accessibility service (same process).
 * No DI framework, no singletons holding Activities.
 */
class AppContainer(
    context: Context,
    prefsFileName: String = "splash_skipper_prefs"
) {
    val appContext: Context = context.applicationContext
    /** Process-lifetime scope shared with the keep-alive controller. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create {
        appContext.preferencesDataStoreFile(prefsFileName)
    }

    val settingsRepository = SettingsRepository(dataStore, appScope)
    val recordsRepository = RecordsRepository(dataStore, appScope)
    val ruleRepository = RuleRepository(appContext)
    val appListRepository = AppListRepository(appContext)
    val appIconLoader = AppIconLoader(appContext)

    init {
        appScope.launch(Dispatchers.IO) {
            settingsRepository.recordRuleVersion(
                if (ruleRepository.isFallback) "fallback:${ruleRepository.version}" else ruleRepository.version
            )
        }
    }
}
