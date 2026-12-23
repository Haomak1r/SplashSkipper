package com.example.splashskipper.service

import android.app.Notification
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Round 8 C: KeepAliveService / BootReceiver Manifest declarations and notification copy. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KeepAliveServiceManifestTest {
    @Test
    fun keepAliveServiceAndBootReceiverAreDeclaredCorrectly() {
        val app = RuntimeEnvironment.getApplication()
        val serviceInfo: ServiceInfo = app.packageManager.getServiceInfo(
            ComponentName(app, KeepAliveService::class.java),
            0
        )
        assertFalse(serviceInfo.exported)
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            serviceInfo.foregroundServiceType
        )

        val receiver = app.packageManager.getReceiverInfo(
            ComponentName(app, BootReceiver::class.java),
            PackageManager.GET_META_DATA
        )
        assertTrue("BootReceiver must be exported for BOOT_COMPLETED", receiver.exported)

        val resolved = app.packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_BOOT_COMPLETED), 0)
        assertTrue(
            "BootReceiver must listen to BOOT_COMPLETED",
            resolved.any { it.activityInfo?.name == BootReceiver::class.java.name }
        )
    }

    @Test
    fun runningNotificationHasExactCopyPauseActionAndContentIntent() {
        val app = RuntimeEnvironment.getApplication()
        assertEquals("清屏运行中 · 今日已拦截 5 次", KeepAliveService.runningText(5))
        val notification = KeepAliveService.buildRunningNotification(app, 5)
        assertEquals(
            "清屏运行中 · 今日已拦截 5 次",
            notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        )
        assertNotNull(notification.contentIntent)
        assertEquals(1, notification.actions.size)
        assertEquals("暂停", notification.actions[0].title.toString())

        val notRunning = KeepAliveService.buildNotRunningNotification(app)
        assertEquals(
            "清屏未运行，点此重新开启",
            notRunning.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        )
        assertNotNull(notRunning.contentIntent)
    }
}
