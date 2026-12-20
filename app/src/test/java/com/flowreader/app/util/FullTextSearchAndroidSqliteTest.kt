package com.flowreader.app.util

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Runs the **production** index — the shipped [FullTextSearch.SCHEMA_SQL], triggers, query constants
 * and `CjkTokenizer` streams — against the same AOSP SQLite that Android ships, via Robolectric's
 * native SQLite runtime.
 *
 * This exists because [FullTextSearchEngineTest] runs on `sqlite-jdbc`, which bundles FTS5, while
 * Android's `libsqlite.so` does **not** (`SQLITE_ENABLE_FTS5` is absent from the platform build).
 * That mismatch is exactly how v56.6.3 shipped with every search broken on device — `CREATE VIRTUAL
 * TABLE ... USING fts5` threw `no such module: fts5` at initialize time, while every JVM test using
 * sqlite-jdbc stayed green. The first test below pins the platform limitation itself; the rest
 * pin that the schema and queries work on this engine.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FullTextSearchAndroidSqliteTest {

    private lateinit var context: Context
    private lateinit var fts: FullTextSearch

    private companion object {
        const val BOOK_A = 5L
        const val BOOK_B = 6L
        const val CHAPTER_TEXT = "第一章：这是一个关于心流阅读的故事，江南的春天格外温柔。"
        const val MIXED_TEXT = "潮流Flow Reader 上海1949年的阅读记录"
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fts = FullTextSearch(context)
    }

    @After
    fun tearDown() {
        fts.close()
    }

    @Test
    fun androidSqliteHasNoFts5Module() {
        // The premise of the v56.7.1 fix. If a future Android ships FTS5 this fails loudly, and the
        // FTS4 schema remains valid regardless.
        val db: SQLiteDatabase = context.openOrCreateDatabase("fts5_probe.db", Context.MODE_PRIVATE, null)
        try {
            val error = runCatching {
                db.execSQL("CREATE VIRTUAL TABLE probe USING fts5(x)")
            }.exceptionOrNull()
            assertTrue(
                "AOSP SQLite unexpectedly created an fts5 table; the schema premise changed: $error",
                error != null
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun productionSchemaInitializesAndSearchesOnAndroidSqlite() = runBlocking {
        fts.initialize()
        fts.indexChapter(BOOK_A, 0, "第一章 风起", CHAPTER_TEXT)

        // The bug that broke every Chinese search on device: a word in the middle of a clause.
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
    fun singleCharacterQueryMatchesThroughThePrefixPhraseForm() = runBlocking {
        fts.initialize()
        fts.indexChapter(BOOK_A, 0, "第一章 风起", CHAPTER_TEXT)

        assertEquals(1, fts.search(BOOK_A, "心").size)
        assertEquals(1, fts.search(BOOK_A, "春").size)
        assertEquals(0, fts.search(BOOK_A, "秋").size)
    }

    @Test
    fun bigramPhrasesRespectOrderOnAndroidSqlite() = runBlocking {
        fts.initialize()
        fts.indexChapter(BOOK_B, 0, "重叠", "海上上海")

        assertEquals(1, fts.search(BOOK_B, "海上上海").size)
        assertEquals(0, fts.search(BOOK_B, "上海海上").size)
    }

    @Test
    fun searchIsScopedToTheBookAndMetadataIsNotIndexed() = runBlocking {
        fts.initialize()
        fts.indexChapter(BOOK_A, 0, "第一章 风起", CHAPTER_TEXT)
        fts.indexChapter(BOOK_B, 0, "另一本书", "完全不相关的另一本书的内容")

        assertEquals(1, fts.search(BOOK_B, "另一本书").size)
        assertEquals(0, fts.search(BOOK_A, "另一本书").size)
        // book_id / chapter_index / content are notindexed.
        assertEquals(0, fts.search(BOOK_A, "5").size)
        // ...but title_indexed is: it is the bigram stream of the chapter title.
        assertEquals(1, fts.search(BOOK_A, "风起").size)

        val global = fts.searchAll("另一本书")
        assertEquals(listOf(BOOK_B), global.map { it.bookId })
    }

    @Test
    fun globalSearchSpansBooksAndPagesStably() = runBlocking {
        fts.initialize()
        fts.indexChapter(BOOK_A, 0, "第一章 风起", CHAPTER_TEXT)
        fts.indexChapter(BOOK_A, 1, "第二章 混排", MIXED_TEXT)
        fts.indexChapter(BOOK_B, 0, "另一本书", "另一本也提到心流的书")
        fts.indexChapter(BOOK_B, 1, "再一本", "又一段提到心流的内容")

        val all = fts.searchAll("心流")
        assertEquals(setOf(BOOK_A, BOOK_B), all.map { it.bookId }.toSet())

        val first = fts.searchAll("心流", maxResults = 1, offset = 0)
        val second = fts.searchAll("心流", maxResults = 1, offset = 1)
        val third = fts.searchAll("心流", maxResults = 1, offset = 2)
        assertEquals(1, first.size)
        assertEquals(1, second.size)
        assertEquals(1, third.size)
        assertEquals(3, (first + second + third).map { it.bookId to it.chapterIndex }.distinct().size)
    }

    @Test
    fun reindexingAndDeletingKeepTheExternalContentIndexConsistent() = runBlocking {
        fts.initialize()
        fts.indexChapter(BOOK_A, 0, "第一章 风起", CHAPTER_TEXT)
        fts.markBookIndexed(BOOK_A, 1)
        fts.indexChapter(BOOK_A, 1, "第二章 混排", MIXED_TEXT)

        // Same DELETE + INSERT path as production re-indexing.
        fts.indexChapter(BOOK_A, 0, "第一章 风起", "彻底换掉的新内容")
        assertEquals(0, fts.search(BOOK_A, "心流").size)
        assertEquals(1, fts.search(BOOK_A, "新内容").size)
        assertEquals(1, fts.search(BOOK_A, "1949").size)

        // DELETE triggers must remove the terms for a row that no longer exists.
        fts.deleteBookContent(BOOK_A)
        assertEquals(0, fts.search(BOOK_A, "新内容").size)
        assertEquals(0, fts.search(BOOK_A, "1949").size)
        assertFalse(BOOK_A in fts.indexedBookIds())

        // And the index survives a full clear plus rebuild.
        fts.indexChapter(BOOK_B, 0, "另一本书", "另一本也提到心流的书")
        fts.markBookIndexed(BOOK_B, 1)
        fts.deleteAllContent()
        assertEquals(emptyList<FtsSearchResult>(), fts.searchAll("心流"))
        assertTrue(fts.indexedBookIds().isEmpty())
    }

    @Test
    fun completionMarkersRoundTrip() = runBlocking {
        fts.initialize()
        fts.indexChapter(BOOK_A, 0, "第一章", CHAPTER_TEXT)
        // Content without a marker is a partially indexed book.
        assertTrue(fts.indexedBookIds().isEmpty())

        fts.markBookIndexed(BOOK_A, 1)
        assertEquals(setOf(BOOK_A), fts.indexedBookIds())
        fts.markBookIndexed(BOOK_A, 2)
        assertEquals(setOf(BOOK_A), fts.indexedBookIds())
    }
}
