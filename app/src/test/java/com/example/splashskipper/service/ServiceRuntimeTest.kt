package com.example.splashskipper.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 1.6: ServiceRuntime state exposed to the UI can be set and cleared without getting stuck. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ServiceRuntimeTest {

    @Test
    fun filterApplyFailedFlagCanBeSetAndCleared() {
        ServiceRuntime.setFilterApplyFailed(true)
        assertTrue(ServiceRuntime.filterApplyFailed.value)
        // Service reconnect / successful re-apply clears the flag so the UI hint disappears.
        ServiceRuntime.setFilterApplyFailed(false)
        assertFalse(ServiceRuntime.filterApplyFailed.value)
    }

    @Test
    fun unsupportedPackagesAreDedupedPerPackage() {
        val pkg1 = "com.example.unsupported.one"
        val pkg2 = "com.example.unsupported.two"
        assertTrue(ServiceRuntime.markUnsupportedOnce(pkg1))
        assertFalse(ServiceRuntime.markUnsupportedOnce(pkg1))
        assertTrue(pkg1 in ServiceRuntime.unsupportedPackages.value)
        assertTrue(ServiceRuntime.markUnsupportedOnce(pkg2))
        assertTrue(ServiceRuntime.unsupportedPackages.value.containsAll(listOf(pkg1, pkg2)))
        assertTrue(ServiceRuntime.isUnsupported(pkg1))
        assertFalse(ServiceRuntime.isUnsupported("com.example.supported"))
    }
}
