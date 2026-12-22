package com.example.splashskipper.ui

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.splashskipper.data.AppIconLoader
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.DISCLOSURE_VERSION
import com.example.splashskipper.data.LaunchableApp
import com.example.splashskipper.data.RecordsState
import com.example.splashskipper.di.AppContainer
import com.example.splashskipper.service.AccessibilityStatus
import com.example.splashskipper.service.ServiceRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class UiState(
    val settingsLoaded: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val records: RecordsState = RecordsState(),
    val serviceConnected: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val ruleVersion: String = "",
    val ruleIsFallback: Boolean = false,
    val ruleErrorCount: Int = 0
)

@Immutable
data class AppListState(
    val loading: Boolean = true,
    val apps: List<LaunchableApp> = emptyList()
)

class AppViewModel(private val container: AppContainer) : ViewModel() {
    private val systemAccessibilityEnabled = MutableStateFlow(false)
    private val _appList = MutableStateFlow(AppListState())
    val appList: StateFlow<AppListState> = _appList.asStateFlow()

    val iconLoader: AppIconLoader get() = container.appIconLoader

    private val rules = container.ruleRepository.loaded

    val uiState: StateFlow<UiState> = combine(
        container.settingsRepository.state,
        container.settingsRepository.loaded,
        container.recordsRepository.state,
        ServiceRuntime.connected,
        systemAccessibilityEnabled
    ) { settings, loaded, records, connected, a11yEnabled ->
        UiState(
            settingsLoaded = loaded,
            settings = settings,
            records = records,
            serviceConnected = connected,
            accessibilityEnabled = a11yEnabled,
            ruleVersion = rules.version,
            ruleIsFallback = rules.isFallback,
            ruleErrorCount = rules.errors.size
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    init {
        refreshAppList()
    }

    fun refreshAccessibilityEnabled(context: Context) {
        systemAccessibilityEnabled.value = AccessibilityStatus.isEnabled(context.applicationContext)
    }

    fun refreshAppList() {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) {
                runCatching { container.appListRepository.loadLaunchableApps() }.getOrDefault(emptyList())
            }
            _appList.value = AppListState(loading = false, apps = apps)
        }
    }

    fun acceptConsent() {
        viewModelScope.launch {
            container.settingsRepository.acceptConsent(DISCLOSURE_VERSION, System.currentTimeMillis())
        }
    }

    fun dismissOnboarding() {
        viewModelScope.launch { container.settingsRepository.setOnboardingDismissed(true) }
    }

    fun acknowledgeServiceSetup() {
        viewModelScope.launch { container.settingsRepository.setServiceSetupAcknowledged(true) }
    }

    fun setMasterEnabled(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setMasterEnabled(enabled) }
    }

    fun setAppSelected(packageName: String, selected: Boolean) {
        viewModelScope.launch { container.settingsRepository.setAppSelected(packageName, selected) }
    }

    fun setAppAutoClick(packageName: String, autoClick: Boolean) {
        viewModelScope.launch { container.settingsRepository.setAppAutoClick(packageName, autoClick) }
    }

    fun clearAllSelections() {
        viewModelScope.launch { container.settingsRepository.clearAllSelections() }
    }

    fun withdrawConsentAndDisableService() {
        viewModelScope.launch {
            container.settingsRepository.withdrawConsent()
            ServiceRuntime.requestDisableSelf()
        }
    }

    fun disableAccessibilityService(): Boolean = ServiceRuntime.requestDisableSelf()

    fun clearRecords() {
        viewModelScope.launch { container.recordsRepository.clearAll() }
    }

    fun debugFixtureIntent(): Intent = container.appListRepository.debugFixtureIntent()

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return AppViewModel(container) as T
                }
            }
    }
}
