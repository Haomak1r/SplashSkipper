package com.example.splashskipper.service

import android.Manifest
import android.content.ComponentName
import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Feature E: the tile service is declared with the system-held binding permission and an icon. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SkipTileServiceManifestTest {
    @Test
    fun tileServiceIsExportedWithSystemBindingPermissionAndIcon() {
        val app = RuntimeEnvironment.getApplication()
        val info: ServiceInfo = app.packageManager.getServiceInfo(
            ComponentName(app, SkipTileService::class.java),
            0
        )
        assertEquals(Manifest.permission.BIND_QUICK_SETTINGS_TILE, info.permission)
        assertTrue(info.exported)
        assertNotEquals(0, info.icon)
    }
}
