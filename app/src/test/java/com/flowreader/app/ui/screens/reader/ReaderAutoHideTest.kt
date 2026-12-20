package com.flowreader.app.ui.screens.reader

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #9: the chapter/progress bars used to stay on screen for the whole reading session.
 * The overlay now shows briefly on entry, auto-hides, and pauses its countdown while an overlay
 * (dialog, menu, slider) needs it to stay put.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReaderAutoHideTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun visibleControlsAutoHideAfterTheWindow() {
        var hidden = 0
        composeRule.setContent {
            ReaderControlsAutoHideEffect(
                visible = true,
                paused = false,
                onAutoHide = { hidden++ },
                delayMs = 1_000L
            )
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(600L)
        assertEquals(0, hidden)

        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        assertEquals(1, hidden)
    }

    @Test
    fun pausingRestartsTheCountdownInFull() {
        val visible = mutableStateOf(true)
        val paused = mutableStateOf(true)
        var hidden = 0
        composeRule.setContent {
            ReaderControlsAutoHideEffect(
                visible = visible.value,
                paused = paused.value,
                onAutoHide = { hidden++ },
                delayMs = 1_000L
            )
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(2_000L)
        assertEquals(0, hidden)

        composeRule.runOnIdle { paused.value = false }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(600L)
        assertEquals(0, hidden)

        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        assertEquals(1, hidden)
    }

    @Test
    fun hiddenControlsNeverAutoHide() {
        val visible = mutableStateOf(false)
        var hidden = 0
        composeRule.setContent {
            ReaderControlsAutoHideEffect(
                visible = visible.value,
                paused = false,
                onAutoHide = { hidden++ },
                delayMs = 1_000L
            )
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(2_000L)
        assertEquals(0, hidden)

        composeRule.runOnIdle { visible.value = true }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(1_100L)
        composeRule.waitForIdle()
        assertEquals(1, hidden)
    }
}
