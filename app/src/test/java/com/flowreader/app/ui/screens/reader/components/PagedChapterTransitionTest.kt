package com.flowreader.app.ui.screens.reader.components

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * PAGED mode used to stop dead at the last page of a chapter: the tap-zone handler checked
 * `currentPage < pages.size - 1` and did nothing at the edge, and the pager had no page beyond it.
 * These pin the boundary decisions used by both the tap handler and the sentinel-page observer.
 */
class PagedChapterTransitionTest {

    @Test
    fun forwardFlipsWithinTheChapter() {
        assertEquals(PagedTurn.Page(1), pagedForwardTurn(currentPage = 0, pageCount = 3, hasNextChapter = true))
        assertEquals(PagedTurn.Page(2), pagedForwardTurn(currentPage = 1, pageCount = 3, hasNextChapter = true))
    }

    @Test
    fun forwardOnTheLastPageEntersTheNextChapter() {
        assertEquals(PagedTurn.NextChapter, pagedForwardTurn(currentPage = 2, pageCount = 3, hasNextChapter = true))
    }

    @Test
    fun forwardOnTheLastPageOfTheLastChapterIsANoOp() {
        assertEquals(PagedTurn.NoOp, pagedForwardTurn(currentPage = 2, pageCount = 3, hasNextChapter = false))
    }

    @Test
    fun singlePageChapterAdvancesForward() {
        assertEquals(PagedTurn.NextChapter, pagedForwardTurn(currentPage = 0, pageCount = 1, hasNextChapter = true))
        assertEquals(PagedTurn.NoOp, pagedForwardTurn(currentPage = 0, pageCount = 1, hasNextChapter = false))
    }

    @Test
    fun backwardFlipsWithinTheChapter() {
        assertEquals(PagedTurn.Page(1), pagedBackwardTurn(currentPage = 2, hasPreviousChapter = true))
        assertEquals(PagedTurn.Page(0), pagedBackwardTurn(currentPage = 1, hasPreviousChapter = true))
    }

    @Test
    fun backwardOnTheFirstPageEntersThePreviousChapter() {
        assertEquals(PagedTurn.PreviousChapter, pagedBackwardTurn(currentPage = 0, hasPreviousChapter = true))
    }

    @Test
    fun backwardOnTheFirstPageOfTheFirstChapterIsANoOp() {
        assertEquals(PagedTurn.NoOp, pagedBackwardTurn(currentPage = 0, hasPreviousChapter = false))
    }
}
