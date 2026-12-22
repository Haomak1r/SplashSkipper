package com.example.splashskipper.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.splashskipper.MainActivity
import com.example.splashskipper.R
import com.example.splashskipper.SplashSkipperApplication
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.di.AppContainer
import com.example.splashskipper.engine.TileStatePolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Quick Settings tile: shows the effective pause state and toggles ONLY the master switch.
 * It never starts or keeps any accessibility service alive, holds no foreground/background
 * service and requests no permission; the system binds it via the system-held
 * BIND_QUICK_SETTINGS_TILE declaration in AndroidManifest.xml.
 *
 * Observations are scoped to listening: the collector is cancelled in onStopListening /
 * onTileRemoved, and the whole scope is cancelled in onDestroy so unbinding never leaks jobs.
 */
class SkipTileService : TileService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null

    private val container: AppContainer
        get() = (application as SplashSkipperApplication).container

    override fun onTileAdded() {
        super.onTileAdded()
        refreshTile()
    }

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
        startObserving()
    }

    override fun onStopListening() {
        super.onStopListening()
        stopObserving()
    }

    override fun onTileRemoved() {
        super.onTileRemoved()
        stopObserving()
    }

    override fun onDestroy() {
        stopObserving()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        val settings = container.settingsRepository.state.value
        val next = TileStatePolicy.toggledMasterEnabled(settings.consentAccepted, settings.masterEnabled)
        if (next == null) {
            // Not consented yet: open the app main UI instead of toggling anything.
            openMainActivity()
            return
        }
        serviceScope.launch {
            container.settingsRepository.setMasterEnabled(next)
            refreshTile()
        }
    }

    private fun startObserving() {
        observeJob?.cancel()
        observeJob = serviceScope.launch {
            combine(
                container.settingsRepository.state,
                ServiceRuntime.connected
            ) { settings, connected -> settings to connected }
                .collect { (settings, connected) -> updateTile(settings, connected) }
        }
    }

    private fun stopObserving() {
        observeJob?.cancel()
        observeJob = null
    }

    private fun refreshTile() {
        updateTile(container.settingsRepository.state.value, ServiceRuntime.connected.value)
    }

    private fun updateTile(settings: AppSettings, connected: Boolean) {
        val tile = qsTile ?: return
        val state = TileStatePolicy.state(settings.consentAccepted, settings.masterEnabled, connected)
        tile.state = if (state.active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.app_name)
        tile.subtitle = state.subtitle
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_skip)
        tile.updateTile()
    }

    // The Intent overload is deprecated on API 34+ and guarded below; older releases only
    // provide that overload, so the version-checked fallback is intentional.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openMainActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }
}
