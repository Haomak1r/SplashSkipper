package com.example.splashskipper.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TileStatePolicyTest {

    @Test
    fun noConsentShowsNotConfiguredAndOpensApp() {
        for (connected in listOf(true, false)) {
            val state = TileStatePolicy.state(consentAccepted = false, masterEnabled = true, serviceConnected = connected)
            assertFalse(state.active)
            assertEquals("未设置", state.subtitle)
            assertTrue(state.openMainOnClick)
        }
        assertNull(TileStatePolicy.toggledMasterEnabled(consentAccepted = false, masterEnabled = false))
        assertNull(TileStatePolicy.toggledMasterEnabled(consentAccepted = false, masterEnabled = true))
    }

    @Test
    fun masterOffIsPausedInactiveAndTapResumes() {
        for (connected in listOf(true, false)) {
            val state = TileStatePolicy.state(consentAccepted = true, masterEnabled = false, serviceConnected = connected)
            assertFalse(state.active)
            assertEquals("已暂停", state.subtitle)
            assertFalse(state.openMainOnClick)
        }
        assertEquals(true, TileStatePolicy.toggledMasterEnabled(consentAccepted = true, masterEnabled = false))
    }

    @Test
    fun masterOnWithConnectedServiceIsActiveAndTapPauses() {
        val state = TileStatePolicy.state(consentAccepted = true, masterEnabled = true, serviceConnected = true)
        assertTrue(state.active)
        assertEquals("已开启", state.subtitle)
        assertFalse(state.openMainOnClick)
        assertEquals(false, TileStatePolicy.toggledMasterEnabled(consentAccepted = true, masterEnabled = true))
    }

    @Test
    fun masterOnWithoutConnectedServiceIsActiveWithServiceNotRunningSubtitle() {
        val state = TileStatePolicy.state(consentAccepted = true, masterEnabled = true, serviceConnected = false)
        assertTrue(state.active)
        assertEquals("服务未运行", state.subtitle)
        assertFalse(state.openMainOnClick)
        assertEquals(false, TileStatePolicy.toggledMasterEnabled(consentAccepted = true, masterEnabled = true))
    }
}
