package com.flowreader.app

import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.flowreader.app.data.repository.SettingsRepositoryImpl
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * End-to-end import smoke test: shares a real `.txt` file via `ACTION_VIEW` (the same path an
 * external app uses), then walks Library -> BookDetail -> Reader. It covers the capped import
 * pipeline, Room insertion, navigation and reader chapter rendering on a real device SQLite.
 */
@RunWith(AndroidJUnit4::class)
class ImportAndReadInstrumentedTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var importedFile: File

    @Before
    fun setUp() {
        val context = targetContext()
        runBlocking {
            SettingsRepositoryImpl(context).setOnboardingCompleted()
        }
        val shareDir = File(context.cacheDir, "share_cards").apply { mkdirs() }
        importedFile = File(shareDir, "仪器导入测试.txt").apply {
            writeText(
                """
                第一章 心流
                这是用于验证从系统分享导入并打开阅读器的测试正文。
                仪器测试通过书架进入详情页，再进入阅读器查看这一行。
                """.trimIndent(),
                Charsets.UTF_8
            )
        }
    }

    @After
    fun tearDown() {
        importedFile.delete()
    }

    @Test
    fun sharedTxtImportsAndOpensInReader() {
        val context = targetContext()
        val uri = FileProvider.getUriForFile(
            context,
            "com.flowreader.app.fileprovider",
            importedFile
        )
        // MainActivity clears intent.data/EXTRA_STREAM after consuming them (to avoid double
        // imports on configuration change). ActivityScenario matches lifecycle events with
        // Intent.filterEquals, which compares action/data/type/component but ignores extras, so
        // deliver the URI through EXTRA_STREAM and omit a MIME type to keep the launch intent
        // stable across onCreate.
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val scenario = ActivityScenario.launch<MainActivity>(intent)
        try {
            composeRule.waitUntil(timeoutMillis = 30_000) {
                composeRule.onAllNodesWithText("仪器导入测试").fetchSemanticsNodes().isNotEmpty()
            }

            val titleNodes = composeRule.onAllNodesWithText("仪器导入测试")
            assertTrue(titleNodes.fetchSemanticsNodes().isNotEmpty())
            titleNodes[0].performClick()

            composeRule.waitUntil(timeoutMillis = 15_000) {
                composeRule.onAllNodesWithText(context.getString(R.string.book_detail_title))
                    .fetchSemanticsNodes().isNotEmpty()
            }

            val startReading = context.getString(R.string.book_detail_start_reading)
            val continueReading = context.getString(R.string.book_detail_continue_reading)
            composeRule.waitUntil(timeoutMillis = 15_000) {
                composeRule.onAllNodesWithText(startReading).fetchSemanticsNodes().isNotEmpty() ||
                    composeRule.onAllNodesWithText(continueReading).fetchSemanticsNodes().isNotEmpty()
            }
            val readLabel = if (composeRule.onAllNodesWithText(startReading).fetchSemanticsNodes().isNotEmpty()) {
                startReading
            } else {
                continueReading
            }
            composeRule.onAllNodesWithText(readLabel)[0].performClick()

            composeRule.waitUntil(timeoutMillis = 30_000) {
                composeRule.onAllNodesWithText("这是用于验证从系统分享导入并打开阅读器的测试正文。", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            scenario.close()
        }
    }
}
