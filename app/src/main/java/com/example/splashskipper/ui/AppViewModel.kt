package com.example.splashskipper.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.splashskipper.data.AppIconLoader
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.BackupParseResult
import com.example.splashskipper.data.CustomTextUpdateResult
import com.example.splashskipper.data.DISCLOSURE_VERSION
import com.example.splashskipper.data.LaunchableApp
import com.example.splashskipper.data.RecordsState
import com.example.splashskipper.data.SettingsBackup
import com.example.splashskipper.data.SettingsBackupData
import com.example.splashskipper.data.SkipRecord
import com.example.splashskipper.di.AppContainer
import com.example.splashskipper.service.AccessibilityStatus
import com.example.splashskipper.service.ServiceRuntime
import com.example.splashskipper.ui.components.CSV_UTF8_BOM
import com.example.splashskipper.ui.components.buildRecordsCsv
import com.example.splashskipper.ui.components.latestRecordsByPackage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream

@Immutable
data class UiState(
    val settingsLoaded: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val records: RecordsState = RecordsState(),
    val serviceConnected: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val ruleVersion: String = "",
    val ruleIsFallback: Boolean = false,
    val ruleErrorCount: Int = 0,
    /** Selected apps that are currently installed/launchable (uninstalled selections excluded). */
    val selectedInstalledCount: Int = 0,
    val installedPackages: Set<String> = emptySet(),
    val unsupportedPackages: Set<String> = emptySet(),
    val filterApplyFailed: Boolean = false,
    /** True when the user granted "ignore battery optimizations" for this app. */
    val batteryOptimizationIgnored: Boolean = false,
    /** POST_NOTIFICATIONS / system notification switch state (optional, Android 13+). */
    val notificationsGranted: Boolean = true,
    /** consentAccepted && accessibilityEnabled && serviceConnected && masterEnabled && selected > 0 */
    val engineReady: Boolean = false,
    /** True during the short neutral "正在确认服务状态…" window after returning to the app. */
    val serviceConfirming: Boolean = false,
    /** Latest stored record per package (derived in the ViewModel, at most 200 records scanned). */
    val lastRecords: Map<String, SkipRecord> = emptyMap()
)

@Immutable
data class AppListState(
    val initialLoading: Boolean = true,
    val refreshing: Boolean = false,
    val apps: List<LaunchableApp> = emptyList(),
    val error: Boolean = false
)

/** Structured result of "撤回同意并关闭服务" (F2). */
data class WithdrawResult(
    val consentPersisted: Boolean,
    val disableRequested: Boolean
)

class AppViewModel(private val container: AppContainer) : ViewModel() {
    private val systemAccessibilityEnabled = MutableStateFlow(false)
    private val confirmingService = MutableStateFlow(false)
    private val _appList = MutableStateFlow(AppListState())
    val appList: StateFlow<AppListState> = _appList.asStateFlow()

    private val uiMessage = Channel<String>(Channel.BUFFERED)
    val uiMessages: Flow<String> = uiMessage.receiveAsFlow()

    /** Validated settings backup waiting for the user's overwrite confirmation dialog. */
    private val _pendingImport = MutableStateFlow<SettingsBackupData?>(null)
    val pendingImport: StateFlow<SettingsBackupData?> = _pendingImport.asStateFlow()

    private var appListJob: Job? = null
    private var appListGeneration = 0L
    private var hasLoadedOnce = false
    private var confirmingJob: Job? = null

    val iconLoader: AppIconLoader get() = container.appIconLoader

    private data class Connectivity(
        val connected: Boolean,
        val accessibilityEnabled: Boolean,
        val confirming: Boolean
    )

    private data class CoreState(
        val settings: AppSettings,
        val loaded: Boolean,
        val records: RecordsState,
        val connectivity: Connectivity
    )

    private val connectivityFlow = combine(
        ServiceRuntime.connected,
        systemAccessibilityEnabled,
        confirmingService
    ) { connected, a11y, confirming ->
        Connectivity(
            connected = connected,
            accessibilityEnabled = a11y,
            confirming = confirming && !connected
        )
    }

    private val coreFlow = combine(
        container.settingsRepository.state,
        container.settingsRepository.loaded,
        container.recordsRepository.state,
        connectivityFlow
    ) { settings, loaded, records, connectivity ->
        CoreState(settings, loaded, records, connectivity)
    }

    private val rules = container.ruleRepository.loaded

    private val batteryOptimizationIgnored = MutableStateFlow(false)
    private val notificationsGranted = MutableStateFlow(true)
    private val systemPermissionsFlow = combine(
        batteryOptimizationIgnored,
        notificationsGranted
    ) { batteryIgnored, notifications -> batteryIgnored to notifications }

    val uiState: StateFlow<UiState> = combine(
        coreFlow,
        _appList,
        ServiceRuntime.unsupportedPackages,
        ServiceRuntime.filterApplyFailed,
        systemPermissionsFlow
    ) { core, appList, unsupported, filterApplyFailed, permissions ->
        val installedPackages = appList.apps.mapTo(HashSet()) { it.packageName }
        val settings = core.settings
        val selectedInstalled = settings.apps.count { (pkg, cfg) -> cfg.selected && pkg in installedPackages }
        val conn = core.connectivity
        UiState(
            settingsLoaded = core.loaded,
            settings = settings,
            records = core.records,
            serviceConnected = conn.connected,
            accessibilityEnabled = conn.accessibilityEnabled,
            ruleVersion = rules.version,
            ruleIsFallback = rules.isFallback,
            ruleErrorCount = rules.errors.size,
            selectedInstalledCount = selectedInstalled,
            installedPackages = installedPackages,
            unsupportedPackages = unsupported,
            filterApplyFailed = filterApplyFailed,
            batteryOptimizationIgnored = permissions.first,
            notificationsGranted = permissions.second,
            engineReady = settings.consentAccepted && conn.accessibilityEnabled && conn.connected &&
                settings.masterEnabled && selectedInstalled > 0,
            serviceConfirming = conn.confirming,
            lastRecords = latestRecordsByPackage(core.records.records)
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    init {
        refreshAppList(force = true)
        // Re-query the system authorization list whenever the service connection changes.
        viewModelScope.launch {
            ServiceRuntime.connected.collect { connected ->
                if (connected) {
                    confirmingJob?.cancel()
                    confirmingService.value = false
                }
                systemAccessibilityEnabled.value = AccessibilityStatus.isEnabled(container.appContext)
            }
        }
        // Local record persistence failures are surfaced once per failure streak (C6).
        viewModelScope.launch {
            container.recordsRepository.writeFailure.collect {
                notify(RECORDS_WRITE_FAILED_MESSAGE)
            }
        }
    }

    private fun notify(message: String) {
        uiMessage.trySend(message)
    }

    /**
     * Refreshes visibility of the system accessibility toggle. When the system says "enabled" but
     * the service has not connected yet, a 1.5s neutral "正在确认服务状态…" window is started (F4);
     * it ends early as soon as ServiceRuntime.connected becomes true.
     */
    fun refreshAccessibilityEnabled(context: Context) {
        val enabled = AccessibilityStatus.isEnabled(context.applicationContext)
        systemAccessibilityEnabled.value = enabled
        if (enabled && !ServiceRuntime.connected.value) {
            confirmingService.value = true
            confirmingJob?.cancel()
            confirmingJob = viewModelScope.launch {
                delay(CONFIRMING_WINDOW_MS)
                confirmingService.value = false
            }
        } else {
            confirmingJob?.cancel()
            confirmingService.value = false
        }
    }

    /**
     * Single-job, generation-guarded app list load (F5). A stale result can never overwrite a
     * newer one. Refresh failure keeps the previous list and sets error=true; initial failure
     * leaves apps empty with error=true. ON_RESUME callers simply call this without force: it is
     * skipped while an initial load or refresh is in flight.
     */
    fun refreshAppList(force: Boolean = false) {
        val current = _appList.value
        if (!force && (current.refreshing || current.initialLoading)) return
        val generation = ++appListGeneration
        appListJob?.cancel()
        val baseApps = current.apps
        val isInitial = !hasLoadedOnce
        appListJob = viewModelScope.launch {
            _appList.value = if (isInitial) {
                AppListState(initialLoading = true, refreshing = false, apps = baseApps, error = false)
            } else {
                AppListState(initialLoading = false, refreshing = true, apps = baseApps, error = false)
            }
            val apps: List<LaunchableApp>? = try {
                withContext(Dispatchers.IO) { container.appListRepository.loadLaunchableApps() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (generation != appListGeneration) return@launch
            if (apps != null) {
                hasLoadedOnce = true
                _appList.value = AppListState(
                    initialLoading = false,
                    refreshing = false,
                    apps = apps,
                    error = false
                )
            } else {
                _appList.value = AppListState(
                    initialLoading = false,
                    refreshing = false,
                    apps = baseApps,
                    error = true
                )
            }
        }
    }

    /** Suspends until consent is persisted (C7). Returns false and notifies on failure. */
    suspend fun acceptConsent(): Boolean {
        val ok = try {
            container.settingsRepository.acceptConsent(DISCLOSURE_VERSION, System.currentTimeMillis())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        if (!ok) notify(SAVE_FAILED_MESSAGE)
        return ok
    }

    private fun launchWrite(block: suspend () -> Boolean) {
        viewModelScope.launch {
            val ok = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            if (!ok) notify(SAVE_FAILED_MESSAGE)
        }
    }

    fun dismissOnboarding() {
        launchWrite { container.settingsRepository.setOnboardingDismissed(true) }
    }

    fun acknowledgeServiceSetup() {
        launchWrite { container.settingsRepository.setServiceSetupAcknowledged(true) }
    }

    /** Suspending wizard completion / restart write; returns false on storage failure. */
    suspend fun setSetupCompleted(completed: Boolean): Boolean = try {
        container.settingsRepository.setSetupCompleted(completed)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    /** Wizard mode switch: sets autoClick for all currently selected apps in one atomic write. */
    fun setAllSelectedAutoClick(autoClick: Boolean) {
        launchWrite { container.settingsRepository.setAllSelectedAutoClick(autoClick) }
    }

    fun setMasterEnabled(enabled: Boolean) {
        launchWrite { container.settingsRepository.setMasterEnabled(enabled) }
    }

    fun setSkipToastEnabled(enabled: Boolean) {
        launchWrite { container.settingsRepository.setSkipToastEnabled(enabled) }
    }

    fun setKeepAliveNotificationEnabled(enabled: Boolean) {
        launchWrite { container.settingsRepository.setKeepAliveNotificationEnabled(enabled) }
    }

    fun setAccidentalJumpGuardEnabled(enabled: Boolean) {
        launchWrite { container.settingsRepository.setAccidentalJumpGuardEnabled(enabled) }
    }

    /** Refreshes battery-optimization and notification permission status shown in Settings. */
    fun refreshSystemPermissions(context: Context) {
        val appContext = context.applicationContext
        batteryOptimizationIgnored.value =
            SystemSettingsNavigator.isIgnoringBatteryOptimizations(appContext)
        notificationsGranted.value =
            SystemSettingsNavigator.areNotificationsGranted(appContext)
    }

    fun setAppSelected(packageName: String, selected: Boolean) {
        launchWrite { container.settingsRepository.setAppSelected(packageName, selected) }
    }

    fun setAppAutoClick(packageName: String, autoClick: Boolean) {
        launchWrite { container.settingsRepository.setAppAutoClick(packageName, autoClick) }
    }

    /** Per-app "识别只写「跳过」的按钮" switch; enabling resets the weak preview marker. */
    fun setAppAllowWeakText(packageName: String, allow: Boolean) {
        launchWrite { container.settingsRepository.setAppAllowWeakText(packageName, allow) }
    }

    /** Adds a per-app custom recognition text; input is already validated in the dialog. */
    fun addAppCustomText(packageName: String, text: String) {
        viewModelScope.launch {
            val result = try {
                container.settingsRepository.addAppCustomText(packageName, text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CustomTextUpdateResult.SaveFailed
            }
            if (result is CustomTextUpdateResult.SaveFailed) notify(SAVE_FAILED_MESSAGE)
        }
    }

    /** Removes a per-app custom recognition text from local settings. */
    fun removeAppCustomText(packageName: String, text: String) {
        viewModelScope.launch {
            val result = try {
                container.settingsRepository.removeAppCustomText(packageName, text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CustomTextUpdateResult.SaveFailed
            }
            if (result is CustomTextUpdateResult.SaveFailed) notify(SAVE_FAILED_MESSAGE)
        }
    }

    fun clearAllSelections() {
        launchWrite { container.settingsRepository.clearAllSelections() }
    }

    /** 5.C batch "全选（仅识别）": all currently launchable apps selected in preview mode. */
    fun selectAllAppsForPreview() {
        val packages = _appList.value.apps.map { it.packageName }
        launchWrite { container.settingsRepository.selectAllForPreview(packages) }
    }

    /** 5.C batch "全部设为仅识别": turns auto click off for all selected apps. */
    fun disableAllAutoClick() {
        launchWrite { container.settingsRepository.disableAllAutoClick() }
    }

    /**
     * Withdraws consent, waits (up to 2s) for the persisted state to reflect it, and only then
     * asks the running service to disable itself. Never reports success early (F2).
     */
    suspend fun withdrawConsentAndDisableService(): WithdrawResult {
        val written = try {
            container.settingsRepository.withdrawConsent()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        if (!written) return WithdrawResult(consentPersisted = false, disableRequested = false)
        val persisted = try {
            withTimeoutOrNull(WITHDRAW_STATE_TIMEOUT_MS) {
                container.settingsRepository.state.first { !it.consentAccepted }
            } != null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        if (!persisted) return WithdrawResult(consentPersisted = false, disableRequested = false)
        val disableRequested = ServiceRuntime.requestDisableSelf()
        return WithdrawResult(consentPersisted = true, disableRequested = disableRequested)
    }

    /**
     * Requests disableSelf() and re-queries the system authorization state ~500ms later (C5/F2).
     * Returns whether a connected service accepted the request.
     */
    fun disableAccessibilityService(): Boolean {
        val requested = ServiceRuntime.requestDisableSelf()
        viewModelScope.launch {
            delay(SERVICE_DISABLE_REFRESH_DELAY_MS)
            systemAccessibilityEnabled.value = AccessibilityStatus.isEnabled(container.appContext)
        }
        return requested
    }

    // ---------------------------------------------------------------- 5.A settings backup

    /** Writes the current selection/settings JSON to a SAF document URI; failures show a Snackbar. */
    fun exportSettings(uri: Uri) {
        viewModelScope.launch {
            val json = try {
                SettingsBackup.toJson(container.settingsRepository.state.value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val ok = json != null && writeTextToUri(uri, json)
            notify(if (ok) SETTINGS_EXPORTED_MESSAGE else EXPORT_FAILED_MESSAGE)
        }
    }

    /**
     * Reads + strictly validates a backup file chosen via SAF. Invalid content never changes any
     * state and reports [INVALID_BACKUP_MESSAGE]; a valid file is held in [pendingImport] until
     * the user confirms the overwrite dialog.
     */
    fun importSettingsFromUri(uri: Uri) {
        viewModelScope.launch {
            val result: BackupParseResult? = withContext(Dispatchers.IO) {
                try {
                    val input = container.appContext.contentResolver.openInputStream(uri)
                        ?: return@withContext null
                    val text = input.use { readLimitedBackupText(it) }
                        ?: return@withContext BackupParseResult.Invalid("too large")
                    SettingsBackup.parse(text)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
            when (result) {
                is BackupParseResult.Valid -> _pendingImport.value = result.backup
                is BackupParseResult.Invalid -> notify(INVALID_BACKUP_MESSAGE)
                null -> notify(READ_BACKUP_FAILED_MESSAGE)
            }
        }
    }

    /** Applies the pending backup atomically; preserves consent and records. */
    fun confirmPendingImport() {
        val backup = _pendingImport.value ?: return
        _pendingImport.value = null
        viewModelScope.launch {
            val ok = try {
                container.settingsRepository.importSettings(backup)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            notify(if (ok) SETTINGS_IMPORTED_MESSAGE else SAVE_FAILED_MESSAGE)
        }
    }

    fun cancelPendingImport() {
        _pendingImport.value = null
    }

    private suspend fun writeTextToUri(uri: Uri, text: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val stream = container.appContext.contentResolver.openOutputStream(uri)
                ?: return@withContext false
            stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    /** Reads at most [SettingsBackup.MAX_JSON_CHARS] chars; returns null when the file is larger. */
    private fun readLimitedBackupText(input: InputStream): String? {
        val reader = input.reader(Charsets.UTF_8)
        val builder = StringBuilder()
        val buffer = CharArray(8192)
        while (true) {
            val read = reader.read(buffer)
            if (read < 0) break
            if (builder.length + read > SettingsBackup.MAX_JSON_CHARS) return null
            builder.append(buffer, 0, read)
        }
        return builder.toString()
    }

    // ---------------------------------------------------------------- 5.B CSV records export

    /**
     * Writes all locally stored records to a SAF document URI as RFC 4180 CSV prefixed with a
     * UTF-8 BOM (for Excel). Empty record lists export the header only. Write failures report
     * "导出失败，请重试" via Snackbar.
     */
    fun exportRecordsCsv(uri: Uri) {
        viewModelScope.launch {
            val csv = try {
                CSV_UTF8_BOM + buildRecordsCsv(container.recordsRepository.state.value.records)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val ok = csv != null && writeTextToUri(uri, csv)
            notify(if (ok) RECORDS_EXPORTED_MESSAGE else EXPORT_FAILED_MESSAGE)
        }
    }

    fun clearRecords() {
        viewModelScope.launch {
            try {
                container.recordsRepository.clearAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Write failures are reported once via recordsRepository.writeFailure.
            }
        }
    }

    fun debugFixtureIntent(): Intent = container.appListRepository.debugFixtureIntent()

    companion object {
        const val CONFIRMING_WINDOW_MS = 1_500L
        const val SERVICE_DISABLE_REFRESH_DELAY_MS = 500L
        const val WITHDRAW_STATE_TIMEOUT_MS = 2_000L
        const val SAVE_FAILED_MESSAGE = "保存失败，请重试"
        const val RECORDS_WRITE_FAILED_MESSAGE = "记录保存失败，请检查本机存储空间"
        const val EXPORT_FAILED_MESSAGE = "导出失败，请重试"
        const val INVALID_BACKUP_MESSAGE = "文件格式不正确，未做任何修改"
        const val READ_BACKUP_FAILED_MESSAGE = "读取文件失败，请重试"
        const val SETTINGS_EXPORTED_MESSAGE = "设置已导出"
        const val SETTINGS_IMPORTED_MESSAGE = "设置已导入，所有应用的预览验证标记已重置"
        const val RECORDS_EXPORTED_MESSAGE = "记录已导出"

        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return AppViewModel(container) as T
                }
            }
    }
}
