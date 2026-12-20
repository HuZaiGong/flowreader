package com.flowreader.app.util

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs the production full-text index against the **actual Android platform SQLite** on an
 * emulator or device, not a host JVM driver.
 *
 * [FullTextSearchAndroidSqliteTest] already exercises Robolectric's copy of AOSP SQLite on the
 * host, while [FullTextSearchEngineTest] uses `sqlite-jdbc` (which bundles FTS5). This test closes
 * the remaining gap: it installs the real APK, opens `flowreader_fts.db` with the platform
 * `libsqlite.so`, and verifies FTS4 initialization, bigram search, re-indexing and deletion.
 */
@RunWith(AndroidJUnit4::class)
class FullTextSearchInstrumentedTest {

    private companion object {
        const val DB_NAME = "flowreader_fts.db"
        const val BOOK_A = 5L
        const val BOOK_B = 6L
        const val CHAPTER_TEXT = "第一章：这是一个关于心流阅读的故事，江南的春天格外温柔。"
        const val MIXED_TEXT = "潮流Flow Reader 上海1949年的阅读记录"
    }

    private lateinit var context: Context
    private lateinit var fts: FullTextSearch

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(DB_NAME)
        fts = FullTextSearch(context)
        runBlocking { fts.initialize() }
    }

    @After
    fun tearDown() {
        fts.close()
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun productionSchemaInitializesAndSearchesOnDeviceSqlite() = runBlocking {
        fts.indexChapter(BOOK_A, 0, "第一章 风起", CHAPTER_TEXT)

        for (query in listOf("心流", "故事", "春天", "一个关于")) {
            val results = fts.search(BOOK_A, query)
            assertEquals("query '$query' must match", 1, results.size)
            assertEquals(0, results.single().chapterIndex)
        }

        val hit = fts.search(BOOK_A, "心流").single()
        assertTrue("snippet must be original text: ${hit.matchedText}", hit.matchedText.contains("心流"))
        assertTrue("expected a highlight offset", hit.matchStart >= 0)
        assertEquals(2, hit.matchLength)
    }

    @Test
    fun singleCharacterAndOrderedPhraseQueriesWork() = runBlocking {
        fts.indexChapter(BOOK_A, 0, "第一章 风起", CHAPTER_TEXT)
        fts.indexChapter(BOOK_B, 0, "重叠", "海上上海")

        assertEquals(1, fts.search(BOOK_A, "心").size)
        assertEquals(1, fts.search(BOOK_A, "春").size)
        assertEquals(0, fts.search(BOOK_A, "秋").size)
        assertEquals(1, fts.search(BOOK_B, "海上上海").size)
        assertEquals(0, fts.search(BOOK_B, "上海海上").size)
    }

    @Test
    fun globalSearchReindexAndDeleteStayConsistent() = runBlocking {
        fts.indexChapter(BOOK_A, 0, "第一章 风起", CHAPTER_TEXT)
        fts.indexChapter(BOOK_A, 1, "第二章 混排", MIXED_TEXT)
        fts.indexChapter(BOOK_B, 0, "另一本书", "另一本也提到心流的书")
        fts.markBookIndexed(BOOK_A, 2)
        fts.markBookIndexed(BOOK_B, 1)

        assertEquals(setOf(BOOK_A, BOOK_B), fts.searchAll("心流").map { it.bookId }.toSet())
        assertEquals(setOf(BOOK_A, BOOK_B), fts.indexedBookIds())

        // Re-indexing a chapter must remove the old terms and keep the new ones searchable.
        fts.indexChapter(BOOK_A, 0, "第一章 风起", "彻底换掉的新内容")
        assertEquals(0, fts.search(BOOK_A, "故事").size)
        assertEquals(1, fts.search(BOOK_A, "新内容").size)
        assertEquals(1, fts.search(BOOK_A, "1949").size)

        // Deleting the book removes both the content row and the completion marker.
        fts.deleteBookContent(BOOK_A)
        assertEquals(0, fts.search(BOOK_A, "新内容").size)
        assertEquals(0, fts.search(BOOK_A, "1949").size)
        assertFalse(BOOK_A in fts.indexedBookIds())
        assertEquals(listOf(BOOK_B), fts.searchAll("心流").map { it.bookId })
    }
}
