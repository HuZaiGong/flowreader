package com.flowreader.app.ui.screens.wheel

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.flowreader.app.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WheelScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun errorCardAppearsAfterSpinRejectsAnEmptyWheel() {
        val viewModel = WheelViewModel()
        composeRule.setContent {
            MaterialTheme {
                WheelScreen(onBackClick = {}, viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()

        // Mutate state after the first composition so a derived read that captures the initial
        // uiState value instead of observing the StateFlow would fail this test.
        viewModel.uiState.value.items.forEach { viewModel.removeItem(it.id) }
        viewModel.spin()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("请至少添加一个选项后再旋转").assertIsDisplayed()
    }

    @Test
    fun resultDialogAppearsAfterSpinFinishes() {
        val viewModel = WheelViewModel()
        composeRule.setContent {
            MaterialTheme {
                WheelScreen(onBackClick = {}, viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()

        viewModel.spin()
        viewModel.finishSpin()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(composeRule.activity.getString(R.string.wheel_result_dialog))
            .assertIsDisplayed()
    }
}
