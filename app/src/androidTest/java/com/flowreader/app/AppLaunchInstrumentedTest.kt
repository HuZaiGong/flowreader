package com.flowreader.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumentation smoke test: launches the real Hilt-enabled [MainActivity] and waits for the
 * library screen to compose on an emulator or device.
 */
@RunWith(AndroidJUnit4::class)
class AppLaunchInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun libraryScreenIsDisplayedOnLaunch() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val libraryTitle = context.getString(R.string.library_title)

        composeRule.waitUntil(timeoutMillis = 30_000) {
            composeRule.onAllNodesWithText(libraryTitle).fetchSemanticsNodes().isNotEmpty()
        }
        val titleNodes = composeRule.onAllNodesWithText(libraryTitle).fetchSemanticsNodes()
        assertTrue("Library title '$libraryTitle' must be displayed", titleNodes.isNotEmpty())
    }
}
