package com.example.splashskipper.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.splashskipper.MainActivity
import com.example.splashskipper.R
import com.example.splashskipper.SplashSkipperApplication
import com.example.splashskipper.engine.KeepAlivePolicy
import com.example.splashskipper.engine.NotificationUpdateThrottle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Optional low-priority foreground service that keeps this process alive (raising its priority
 * on OEM ROMs) while the user has consented, the master switch is on and the keep-alive
 * notification toggle is enabled. It never touches other apps and never starts/stops the
 * accessibility service itself (only the system can bind that service).
 *
 * Notification: "清屏运行中 · 今日已拦截 N 次" (tap opens the app; "暂停" action turns the master
 * switch off, which stops this service). Count updates are throttled to at least 1s.
 */
class KeepAliveService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val throttle = NotificationUpdateThrottle(1_000L)
    private var observing = false
    private var lastShownCount: Int = -1
    private var pendingCount: Int = -1
    private var stopped = false

    private val container: com.example.splashskipper.di.AppContainer
        get() = (application as SplashSkipperApplication).container

    private val flushRunnable = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (throttle.shouldUpdate(now)) {
                applyPendingCount()
            } else {
                mainHandler.postDelayed(this, RETRY_DELAY_MS)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> {
                serviceScope.launch {
                    container.settingsRepository.setMasterEnabled(false)
                    stopSelfSafely()
                }
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                stopSelfSafely()
                return START_NOT_STICKY
            }
            else -> Unit
        }
        val settings = container.settingsRepository.state.value
        val flagsEnabled = settings.consentAccepted &&
            settings.masterEnabled &&
            settings.keepAliveNotificationEnabled
        startAsForeground(currentTodayCount())
        if (!flagsEnabled) {
            stopSelfSafely()
            return START_NOT_STICKY
        }
        startObserving()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Android 12+ restricts background FGS starts; startForegroundService is attempted once
        // and any failure (ForegroundServiceStartNotAllowedException etc.) is swallowed.
        val settings = container.settingsRepository.state.value
        if (!stopped && KeepAlivePolicy.shouldRestartOnTaskRemoved(
                settings.consentAccepted,
                settings.masterEnabled,
                settings.keepAliveNotificationEnabled
            )
        ) {
            runCatching {
                ContextCompat.startForegroundService(
                    this,
                    Intent(this, KeepAliveService::class.java).setAction(ACTION_START)
                )
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        stopped = true
        observing = false
        mainHandler.removeCallbacksAndMessages(null)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun currentTodayCount(): Int {
        val today = LocalDate.now().toString()
        return container.recordsRepository.state.value.todayVerifiedFor(today)
    }

    private fun startAsForeground(count: Int) {
        lastShownCount = count
        throttle.shouldUpdate(SystemClock.elapsedRealtime())
        val notification = buildRunningNotification(this, count)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
        }.onFailure {
            stopSelfSafely()
        }
    }

    private fun startObserving() {
        if (observing) return
        observing = true
        serviceScope.launch {
            combine(
                container.settingsRepository.state,
                container.recordsRepository.state
            ) { settings, records -> settings to records }
                .collect { (settings, records) ->
                    val flagsEnabled = settings.consentAccepted &&
                        settings.masterEnabled &&
                        settings.keepAliveNotificationEnabled
                    if (!flagsEnabled) {
                        stopSelfSafely()
                        return@collect
                    }
                    val today = LocalDate.now().toString()
                    requestNotificationUpdate(records.todayVerifiedFor(today))
                }
        }
    }

    private fun requestNotificationUpdate(count: Int) {
        if (stopped || count == lastShownCount) return
        pendingCount = count
        val now = SystemClock.elapsedRealtime()
        if (throttle.shouldUpdate(now)) {
            mainHandler.removeCallbacks(flushRunnable)
            applyPendingCount()
        } else if (!mainHandler.hasCallbacks(flushRunnable)) {
            mainHandler.postDelayed(flushRunnable, RETRY_DELAY_MS)
        }
    }

    private fun applyPendingCount() {
        val count = pendingCount
        if (stopped || count < 0 || count == lastShownCount) return
        lastShownCount = count
        runCatching {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.notify(NOTIFICATION_ID, buildRunningNotification(this, count))
        }
    }

    private fun stopSelfSafely() {
        if (stopped) return
        stopped = true
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    companion object {
        const val ACTION_START = "com.example.splashskipper.action.KEEP_ALIVE_START"
        const val ACTION_STOP = "com.example.splashskipper.action.KEEP_ALIVE_STOP"
        const val ACTION_PAUSE = "com.example.splashskipper.action.KEEP_ALIVE_PAUSE"

        const val CHANNEL_KEEP_ALIVE = "qingping_keep_alive"
        const val CHANNEL_ALERT = "qingping_alert"
        const val NOTIFICATION_ID = 1001
        const val ALERT_NOTIFICATION_ID = 1002
        const val NOT_RUNNING_TITLE = "清屏未运行，点此重新开启"
        private const val RETRY_DELAY_MS = 1_000L

        fun ensureChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val keepAlive = NotificationChannel(
                CHANNEL_KEEP_ALIVE,
                context.getString(R.string.keep_alive_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "常驻低优先级通知，用于在清理后台后提高清屏进程存活率"
                setShowBadge(false)
            }
            val alert = NotificationChannel(
                CHANNEL_ALERT,
                context.getString(R.string.keep_alive_alert_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "无障碍服务未运行时的提醒"
            }
            nm.createNotificationChannel(keepAlive)
            nm.createNotificationChannel(alert)
        }

        fun runningText(todayVerified: Int): String = "清屏运行中 · 今日已拦截 $todayVerified 次"

        fun buildRunningNotification(context: Context, todayVerified: Int): Notification {
            ensureChannels(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val contentIntent = PendingIntent.getActivity(
                context,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val pauseIntent = PendingIntent.getService(
                context,
                1,
                Intent(context, KeepAliveService::class.java).setAction(ACTION_PAUSE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return NotificationCompat.Builder(context, CHANNEL_KEEP_ALIVE)
                .setSmallIcon(R.drawable.ic_tile_skip)
                .setContentTitle(runningText(todayVerified))
                .setContentText("点击打开清屏，可随时暂停")
                .setContentIntent(contentIntent)
                .addAction(R.drawable.ic_tile_skip, "暂停", pauseIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .build()
        }

        fun buildNotRunningNotification(context: Context): Notification {
            ensureChannels(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val contentIntent = PendingIntent.getActivity(
                context,
                2,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return NotificationCompat.Builder(context, CHANNEL_ALERT)
                .setSmallIcon(R.drawable.ic_tile_skip)
                .setContentTitle(NOT_RUNNING_TITLE)
                .setContentText("无障碍服务未开启，点击打开清屏重新设置")
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
        }

        fun showNotRunningNotification(context: Context) {
            runCatching {
                ensureChannels(context)
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                nm.notify(ALERT_NOTIFICATION_ID, buildNotRunningNotification(context))
            }
        }
    }
}
