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

    @Test
    fun extractionFailureRequiresTwoConsecutiveSessionsAndSuccessResetsStreak() {
        val pkg = "com.example.extract.fail"
        // First failed session is tolerated silently: no unsupported mark, no report.
        assertFalse(ServiceRuntime.recordExtractionFailure(pkg))
        assertFalse(ServiceRuntime.isUnsupported(pkg))
        assertFalse(pkg in ServiceRuntime.unsupportedPackages.value)
        // Second consecutive failed session marks the package once.
        assertTrue(ServiceRuntime.recordExtractionFailure(pkg))
        assertTrue(ServiceRuntime.isUnsupported(pkg))
        assertTrue(pkg in ServiceRuntime.unsupportedPackages.value)
        // Further failed sessions never report again (process-lifetime dedupe).
        assertFalse(ServiceRuntime.recordExtractionFailure(pkg))

        val resetPkg = "com.example.extract.reset"
        assertFalse(ServiceRuntime.recordExtractionFailure(resetPkg))
        ServiceRuntime.recordExtractionSuccess(resetPkg)
        // Streak was reset by the successful extraction: one failure is not enough again.
        assertFalse(ServiceRuntime.recordExtractionFailure(resetPkg))
        assertFalse(ServiceRuntime.isUnsupported(resetPkg))
        assertTrue(ServiceRuntime.recordExtractionFailure(resetPkg))
        assertTrue(ServiceRuntime.isUnsupported(resetPkg))
    }
}
