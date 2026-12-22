package com.example.splashskipper.ui

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.splashskipper.ui.screens.DisclosureMode
import com.example.splashskipper.ui.screens.DisclosureScreen
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * E13: Compose UI tests for the disclosure page (F6 review/consent modes and back-stack repair).
 * Executed on the JVM with Robolectric + Compose UI test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class DisclosureBackStackUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun skipClearsBackStackAndReviewCloseReturnsToSettingsWithoutRevealingDisclosureOnBack() {
        lateinit var navController: NavHostController
        var agreeCalls = 0
        var notNowCalls = 0
        var closeCalls = 0

        rule.setContent {
            // Provide the owner explicitly so NavHost's BackHandler registers with the activity's
            // dispatcher (the test rule's host composition does not install it in the view tree).
            CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides TestBackOwner(rule.activity)) {
            MaterialTheme {
                navController = rememberNavController()
                NavHost(navController = navController, startDestination = Routes.WELCOME) {
                    composable(Routes.WELCOME) {
                        Column {
                            Text("欢迎页")
                            Button(onClick = { navController.navigate(Routes.DISCLOSURE_CONSENT) }) { Text("开始设置") }
                            Button(onClick = { navController.navigateAndClear(Routes.MAIN_HOME) }) { Text("暂不开启，先看看") }
                        }
                    }
                    composable(Routes.MAIN_HOME) {
                        Column {
                            Text("首页")
                            Button(onClick = { navController.navigate("settings_tab") }) { Text("去设置") }
                        }
                    }
                    composable("settings_tab") {
                        Column {
                            Text("设置页")
                            Button(onClick = { navController.navigate(Routes.DISCLOSURE_REVIEW) }) { Text("查看披露全文") }
                        }
                    }
                    composable(Routes.DISCLOSURE_REVIEW) {
                        DisclosureScreen(
                            mode = DisclosureMode.REVIEW,
                            onAgreeAndOpen = { agreeCalls++; true },
                            onNotNow = { notNowCalls++; navController.popBackStack() },
                            onClose = { closeCalls++; navController.popBackStack() },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
            }
        }

        // First-run skip -> main home with the whole stack cleared (start destination removed).
        rule.onNodeWithText("暂不开启，先看看").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("首页").assertIsDisplayed()
        rule.onNodeWithText("欢迎页").assertDoesNotExist()
        // navigateAndClear removed the start destination: home is the only content entry.
        rule.runOnUiThread {
            assertEquals(Routes.MAIN_HOME, navController.currentBackStackEntry?.destination?.route)
        }
        rule.onNodeWithText("首页").assertIsDisplayed()
        rule.onNodeWithText("欢迎页").assertDoesNotExist()

        // Home -> Settings -> Review disclosure.
        rule.onNodeWithText("去设置").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("设置页").assertIsDisplayed()
        rule.onNodeWithText("查看披露全文").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("无障碍用途说明").assertIsDisplayed()
        // The footer sits below the full disclosure text, so scroll the page to reach it.
        rule.onNodeWithText("我已了解").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("关闭").assertIsDisplayed()
        // Review mode never shows the consent checkbox / consent CTA for an already-consented user.
        rule.onNodeWithText("同意并去开启").assertDoesNotExist()
        rule.onNodeWithText("暂不开启").assertDoesNotExist()
        assertEquals(0, agreeCalls)
        assertEquals(0, notNowCalls)
        assertEquals(0, closeCalls)

        // Top-right "关闭" only pops back to Settings.
        rule.onNodeWithText("关闭").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("设置页").assertIsDisplayed()
        rule.onNodeWithText("无障碍用途说明").assertDoesNotExist()
        assertEquals(1, closeCalls)
        assertEquals(0, agreeCalls)
        assertEquals(0, notNowCalls)

        // System Back from Settings must not return to the disclosure page.
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.mainClock.advanceTimeBy(1_000L)
        rule.waitForIdle()
        rule.onNodeWithText("无障碍用途说明").assertDoesNotExist()
        rule.onNodeWithText("首页").assertIsDisplayed()

        // Re-open review and close via "我已了解": also only pops back.
        rule.onNodeWithText("去设置").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("查看披露全文").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("我已了解").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("设置页").assertIsDisplayed()
        rule.onNodeWithText("无障碍用途说明").assertDoesNotExist()
        assertTrue(closeCalls == 2)
        assertEquals(0, agreeCalls)
        assertEquals(0, notNowCalls)
    }

    @Test
    fun consentModeRequiresCheckedRowShowsPendingAndNavigatesAfterPersist() {
        val gate = CompletableDeferred<Boolean>()
        var agreeCalls = 0
        var notNowCalls = 0
        lateinit var navController: NavHostController

        rule.setContent {
            MaterialTheme {
                navController = rememberNavController()
                NavHost(navController = navController, startDestination = "consent") {
                    composable("consent") {
                        DisclosureScreen(
                            mode = DisclosureMode.CONSENT,
                            onAgreeAndOpen = {
                                agreeCalls++
                                val ok = gate.await()
                                if (ok) navController.navigate("setup") { launchSingleTop = true }
                                ok
                            },
                            onNotNow = { notNowCalls++ },
                            onClose = {},
                            onBack = null
                        )
                    }
                    composable("setup") { Text("服务设置页") }
                }
            }
        }

        // Unchecked by default -> primary action disabled.
        rule.onNodeWithText("同意并去开启").assertIsNotEnabled()
        rule.onNodeWithText("同意无障碍用途说明", substring = true).performScrollTo().assertIsOff()
        rule.onNodeWithText("同意无障碍用途说明", substring = true).performClick()
        rule.onNodeWithText("同意无障碍用途说明", substring = true).assertIsOn()
        rule.onNodeWithText("同意并去开启").performScrollTo().assertIsEnabled()

        // Click -> pending (loading, disabled, repeated clicks ignored) until the suspend write ends.
        rule.onNodeWithText("同意并去开启").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, agreeCalls)
        rule.onNodeWithText("同意并去开启").assertIsNotEnabled()
        rule.onNodeWithText("同意并去开启").performClick()
        rule.waitForIdle()
        assertEquals("pending button must ignore repeated clicks", 1, agreeCalls)
        rule.onNodeWithText("服务设置页").assertDoesNotExist()

        // Write succeeds -> navigate only after persistence completes.
        rule.runOnUiThread { gate.complete(true) }
        rule.waitForIdle()
        rule.onNodeWithText("服务设置页").assertIsDisplayed()
        assertEquals(1, agreeCalls)
        assertEquals(0, notNowCalls)
    }

    @Test
    fun consentWriteFailureStaysOnDisclosureShowsRetryAndNotNowStillWorks() {
        var attempts = 0
        var notNowCalls = 0
        rule.setContent {
            MaterialTheme {
                DisclosureScreen(
                    mode = DisclosureMode.CONSENT,
                    onAgreeAndOpen = {
                        attempts++
                        false
                    },
                    onNotNow = { notNowCalls++ },
                    onClose = {},
                    onBack = null
                )
            }
        }
        rule.onNodeWithText("同意并去开启").assertIsNotEnabled()
        rule.onNodeWithText("同意无障碍用途说明", substring = true).performScrollTo().performClick()
        rule.onNodeWithText("同意并去开启").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, attempts)
        // Stays on the disclosure page with a retry hint; the button becomes tappable again.
        rule.onNodeWithText("无障碍用途说明").assertIsDisplayed()
        rule.onNodeWithText("保存失败，请重试").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("同意并去开启").assertIsEnabled()
        rule.onNodeWithText("同意并去开启").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(2, attempts)
        rule.onNodeWithText("暂不开启").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, notNowCalls)
    }

    private class TestBackOwner(private val activity: ComponentActivity) : OnBackPressedDispatcherOwner {
        override val lifecycle: Lifecycle get() = activity.lifecycle
        override val onBackPressedDispatcher: OnBackPressedDispatcher get() = activity.onBackPressedDispatcher
    }
}
