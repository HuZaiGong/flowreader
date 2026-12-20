package com.flowreader.app.ui.screens.reader.components

/**
 * What a forward/backward page turn should do in `PAGED` mode.
 *
 * Kept pure and separate from the pager so the chapter-boundary rule — "turning past the last page
 * of a chapter loads the next chapter; turning back past the first loads the previous one" — is
 * unit-testable without a Compose text-measurement harness.
 */
internal sealed interface PagedTurn {
    /** Move to [page], a zero-based page index within the current chapter. */
    data class Page(val page: Int) : PagedTurn

    /** Leave the chapter forward. */
    data object NextChapter : PagedTurn

    /** Leave the chapter backward. */
    data object PreviousChapter : PagedTurn

    /** Nothing to turn to: at the first or last page with no adjacent chapter. */
    data object NoOp : PagedTurn
}

/** The page-turn decision for a forward gesture (tap right zone / swipe toward the next page). */
internal fun pagedForwardTurn(currentPage: Int, pageCount: Int, hasNextChapter: Boolean): PagedTurn = when {
    currentPage < pageCount - 1 -> PagedTurn.Page(currentPage + 1)
    hasNextChapter -> PagedTurn.NextChapter
    else -> PagedTurn.NoOp
}

/** The page-turn decision for a backward gesture (tap left zone / swipe toward the previous page). */
internal fun pagedBackwardTurn(currentPage: Int, hasPreviousChapter: Boolean): PagedTurn = when {
    currentPage > 0 -> PagedTurn.Page(currentPage - 1)
    hasPreviousChapter -> PagedTurn.PreviousChapter
    else -> PagedTurn.NoOp
}
