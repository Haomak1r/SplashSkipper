package com.example.splashskipper.ui

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SystemSettingsNavigatorTest {

    @Test
    fun openAppInfoLaunchesApplicationDetailsForOwnPackage() {
        val app: Application = RuntimeEnvironment.getApplication()
        assertTrue(SystemSettingsNavigator.openAppInfo(app))
        val started = shadowOf(app).nextStartedActivity
        assertNotNull(started)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, started.action)
        assertEquals("package:${app.packageName}", started.data.toString())
        assertTrue((started.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    @Test
    fun openAppInfoReturnsFalseWhenNoActivityCanHandleTheIntent() {
        val base: Application = RuntimeEnvironment.getApplication()
        val failing = object : ContextWrapper(base) {
            override fun startActivity(intent: Intent?) {
                throw ActivityNotFoundException("no activity")
            }

            override fun startActivity(intent: Intent?, options: Bundle?) {
                throw ActivityNotFoundException("no activity")
            }
        }
        assertFalse(SystemSettingsNavigator.openAppInfo(failing))
    }
}
