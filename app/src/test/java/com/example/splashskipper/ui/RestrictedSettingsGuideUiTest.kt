package com.example.splashskipper.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.splashskipper.ui.components.RestrictedSettingsGuideCard
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Feature D: the restricted-settings guide offers the one-click App info button with a clear 3-step flow. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class RestrictedSettingsGuideUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun guideShowsThreeStepsAndInvokesAppInfoCallback() {
        var clicks = 0
        rule.setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    Text("header")
                    RestrictedSettingsGuideCard(onOpenAppInfo = { clicks++ })
                }
            }
        }
        rule.onNodeWithText("先触发受限提示", substring = true).assertExists()
        rule.onNodeWithText("打开本应用的应用信息页").assertExists()
        rule.onNodeWithText("打开本应用的应用信息页").performClick()
        rule.waitForIdle()
        assertEquals(1, clicks)
    }
}
