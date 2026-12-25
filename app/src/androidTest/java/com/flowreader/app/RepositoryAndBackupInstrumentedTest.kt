package com.flowreader.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.flowreader.app.domain.model.Annotation
import com.flowreader.app.domain.model.Book
import com.flowreader.app.domain.model.BookFormat
import com.flowreader.app.domain.model.Bookmark
import com.flowreader.app.domain.repository.BookRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Real-device integration tests for the Room repositories and the JSON backup pipeline. These
 * complement the JVM/Robolectric tests by running against Android's SQLite and file system.
 */
@RunWith(AndroidJUnit4::class)
class RepositoryAndBackupInstrumentedTest {

    private lateinit var graph: InstrumentedTestGraph
    private lateinit var backupFile: File

    @Before
    fun setUp() {
        val context = targetContext()
        context.deleteDatabase("flowreader_fts.db")
        graph = InstrumentedTestGraph(context)
        backupFile = File(context.cacheDir, "instrumented-backup.json")
        backupFile.delete()
    }

    @After
    fun tearDown() {
        backupFile.delete()
        graph.close()
        targetContext().deleteDatabase("flowreader_fts.db")
    }

    @Test
    fun annotationsBookmarksAndProgressSurviveCrudOnDeviceSqlite() = runBlocking {
        val bookId = graph.bookRepository.insertBook(
            Book(
                title = "仪器测试书",
                author = "测试作者",
                filePath = "",
                format = BookFormat.TXT,
                totalChapters = 2
            )
        )

        val annotationId = graph.annotationRepository.insertAnnotation(
            Annotation(
                bookId = bookId,
                chapterIndex = 0,
                startPosition = 2,
                endPosition = 6,
                selectedText = "心流阅读",
                note = "初始笔记"
            )
        )
        val storedAnnotation = graph.annotationRepository.getAnnotationById(annotationId)
        assertNotNull(storedAnnotation)
        assertEquals("心流阅读", storedAnnotation?.selectedText)
        graph.annotationRepository.updateAnnotation(storedAnnotation!!.copy(note = "更新后的笔记"))
        assertEquals(
            "更新后的笔记",
            graph.annotationRepository.getAnnotationById(annotationId)?.note
        )
        graph.annotationRepository.deleteAnnotationById(annotationId)
        assertTrue(graph.annotationRepository.getAnnotationsListByBookId(bookId).isEmpty())

        val bookmark = graph.bookmarkRepository.addBookmark(
            Bookmark(bookId = bookId, chapterIndex = 1, position = 120, text = "书签文本")
        )
        assertEquals(
            listOf(bookmark.id),
            graph.bookmarkRepository.getBookmarksListByBookId(bookId).map { it.id }
        )
        graph.bookmarkRepository.deleteBookmarkById(bookmark.id)
        assertTrue(graph.bookmarkRepository.getBookmarksListByBookId(bookId).isEmpty())

        graph.bookRepository.updateReadingProgress(bookId, chapter = 1, position = 640, progress = 0.5f)
        val updated = graph.bookRepository.getBookById(bookId)
        assertNotNull(updated)
        assertEquals(1, updated?.currentChapter)
        assertEquals(640, updated?.currentPosition)
        assertEquals(0.5f, updated?.readingProgress ?: -1f, 0.001f)
    }

    @Test
    fun backupExportsThenRestoresBooksBookmarksAnnotationsAndProgress() = runBlocking {
        val bookId = graph.bookRepository.insertBook(
            Book(
                title = "备份恢复测试",
                author = "作者",
                filePath = "",
                format = BookFormat.TXT,
                totalChapters = 1
            )
        )
        graph.bookRepository.updateReadingProgress(bookId, chapter = 0, position = 321, progress = 0.25f)
        graph.bookmarkRepository.addBookmark(
            Bookmark(bookId = bookId, chapterIndex = 0, position = 321, text = "书签")
        )
        graph.annotationRepository.insertAnnotation(
            Annotation(
                bookId = bookId,
                chapterIndex = 0,
                startPosition = 0,
                endPosition = 3,
                selectedText = "备份恢复",
                note = "导入后仍应存在"
            )
        )

        val exportResult = graph.backupRepository.exportDataToFile(backupFile)
        assertTrue("export failed: ${exportResult.exceptionOrNull()}", exportResult.isSuccess)
        assertTrue(backupFile.length() > 0)
        val exportedText = backupFile.readText()
        assertTrue(exportedText.contains("备份恢复测试"))

        graph.clearTables()
        assertTrue(graph.bookRepository.getAllBooksSnapshot().isEmpty())

        val importResult = graph.backupRepository.importDataFromFile(backupFile)
        assertTrue("import failed: ${importResult.exceptionOrNull()}", importResult.isSuccess)
        val result = importResult.getOrThrow()
        assertEquals(1, result.booksImported)
        assertEquals(1, result.bookmarksImported)
        assertEquals(1, result.annotationsImported)

        val restoredBooks = graph.bookRepository.getAllBooksSnapshot()
        assertEquals(1, restoredBooks.size)
        val restored = restoredBooks.single()
        assertEquals("备份恢复测试", restored.title)
        assertEquals(321, restored.currentPosition)
        assertEquals(0.25f, restored.readingProgress, 0.001f)
        assertEquals(1, graph.bookmarkRepository.getBookmarksListByBookId(restored.id).size)
        assertEquals(1, graph.annotationRepository.getAnnotationsListByBookId(restored.id).size)
        assertFalse(restored.id <= 0)
    }
}

internal suspend fun BookRepository.getAllBooksSnapshot(): List<Book> = getAllBooks().first()
