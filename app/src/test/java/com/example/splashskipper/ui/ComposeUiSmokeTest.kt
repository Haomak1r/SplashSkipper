package com.example.splashskipper.ui

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ComposeUiSmokeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun composeRendersOnJvm() {
        rule.setContent { Text("你好") }
        rule.onNodeWithText("你好").assertExists()
    }
}
