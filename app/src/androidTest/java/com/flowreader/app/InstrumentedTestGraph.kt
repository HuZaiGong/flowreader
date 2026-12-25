package com.flowreader.app

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.Room
import com.flowreader.app.data.local.AppDatabase
import com.flowreader.app.data.repository.AnnotationRepositoryImpl
import com.flowreader.app.data.repository.BackupRepositoryImpl
import com.flowreader.app.data.repository.BookRepositoryImpl
import com.flowreader.app.data.repository.BookmarkRepositoryImpl
import com.flowreader.app.domain.repository.AnnotationRepository
import com.flowreader.app.domain.repository.BackupRepository
import com.flowreader.app.domain.repository.BookRepository
import com.flowreader.app.domain.repository.BookmarkRepository
import com.flowreader.app.util.FullTextSearch
import kotlinx.coroutines.runBlocking

internal fun targetContext(): Context =
    InstrumentationRegistry.getInstrumentation().targetContext

/**
 * Builds the production repository implementations against an in-memory Room database created
 * on the device. This exercises the real DAOs, SQL and Android SQLite without depending on the
 * application's singleton graph (whose Hilt component is generated from the production source set).
 */
internal class InstrumentedTestGraph(context: Context) : AutoCloseable {
    private val database: AppDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val fullTextSearch = FullTextSearch(context)

    val bookRepository: BookRepository = BookRepositoryImpl(database.bookDao(), fullTextSearch)
    val bookmarkRepository: BookmarkRepository = BookmarkRepositoryImpl(database.bookmarkDao())
    val annotationRepository: AnnotationRepository = AnnotationRepositoryImpl(database.annotationDao())
    val backupRepository: BackupRepository = BackupRepositoryImpl(
        context = context,
        database = database,
        bookDao = database.bookDao(),
        chapterDao = database.chapterDao(),
        bookmarkDao = database.bookmarkDao(),
        annotationDao = database.annotationDao(),
        categoryDao = database.categoryDao(),
        readingStatsDao = database.readingStatsDao(),
        fullTextSearch = fullTextSearch
    )

    fun clearTables() {
        database.clearAllTables()
    }

    override fun close() {
        runBlocking { fullTextSearch.close() }
        database.close()
    }
}
