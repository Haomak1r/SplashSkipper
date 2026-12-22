package com.example.splashskipper.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.RecordsState
import com.example.splashskipper.ui.screens.HomeScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Feature B: animated skip counters still render the new target values after the transition. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class HomeStatsUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun skipCountersRenderUpdatedValuesAfterAnimation() {
        val today = LocalDate.now().toString()
        val state = mutableStateOf(
            UiState(
                settingsLoaded = true,
                settings = AppSettings(consentAccepted = true, consentVersion = 2, masterEnabled = true),
                records = RecordsState(
                    records = emptyList(),
                    todayTriggers = 20,
                    totalTriggers = 40,
                    todayVerified = 12,
                    totalVerified = 34,
                    todayDate = today
                )
            )
        )
        rule.setContent {
            MaterialTheme {
                HomeScreen(
                    uiState = state.value,
                    appLabels = emptyMap(),
                    onOpenDisclosure = {},
                    onOpenAccessibilitySettings = {},
                    onToggleMaster = {},
                    onOpenApps = {},
                    onOpenRecords = {}
                )
            }
        }
        rule.onNodeWithText("12").assertExists()
        rule.onNodeWithText("34").assertExists()

        rule.runOnIdle {
            state.value = state.value.copy(
                records = state.value.records.copy(todayVerified = 13, totalVerified = 35)
            )
        }
        rule.mainClock.advanceTimeBy(400L)
        rule.waitForIdle()
        rule.onNodeWithText("13").assertExists()
        rule.onNodeWithText("35").assertExists()
        rule.onNodeWithText("12").assertDoesNotExist()
        rule.onNodeWithText("34").assertDoesNotExist()
    }
}
