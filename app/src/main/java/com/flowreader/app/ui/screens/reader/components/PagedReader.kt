package com.flowreader.app.ui.screens.reader.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.flowreader.app.R
import com.flowreader.app.core.designsystem.reader.ReaderMetrics
import com.flowreader.app.core.designsystem.reader.ReaderPalette
import com.flowreader.app.core.designsystem.reader.background
import com.flowreader.app.core.designsystem.reader.paragraphSpacing
import com.flowreader.app.core.designsystem.reader.readerBodyStyle
import com.flowreader.app.core.designsystem.reader.readerChapterTitleStyle
import com.flowreader.app.core.designsystem.reader.readerHeadingStyle
import com.flowreader.app.core.designsystem.reader.text
import com.flowreader.app.core.designsystem.token.FlowSpacing
import com.flowreader.app.core.util.ReaderBehavior
import com.flowreader.app.domain.model.Annotation
import com.flowreader.app.domain.model.GestureAction
import com.flowreader.app.domain.model.Chapter
import com.flowreader.app.domain.model.PageMode
import com.flowreader.app.domain.model.ReadingSettings
import com.flowreader.feature.reader.Block
import com.flowreader.feature.reader.ChapterPaginator
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The `PAGED` page-turn mode: the chapter is measured with the live reader styles and split
 * into horizontal pages, then swiped left/right. Tap zones flip a single page instead of the
 * whole chapter; progress folds the page fraction in.
 *
 * Turning past the last page (tap or swipe) loads the next chapter, and turning back past the
 * first loads the previous one — see [pagedForwardTurn] / [pagedBackwardTurn]. Swipes are allowed
 * to travel into a sentinel page just before the first and just after the last page; settling on
 * one is what requests the adjacent chapter. The sentinel only exists when an adjacent chapter
 * exists, so the last chapter of a book simply stops at its last page.
 *
 * Pages are rebuilt when the chapter, the styles or the available size change; the pager
 * state is scoped per chapter (`key(chapterIndex)`) so chapter jumps land on the remembered
 * page.
 */
@Composable
fun PagedReader(
    chapter: Chapter,
    chapterIndex: Int,
    settings: ReadingSettings,
    palette: ReaderPalette,
    fontFamily: FontFamily,
    annotations: List<Annotation>,
    currentPosition: Int,
    hasPreviousChapter: Boolean,
    hasNextChapter: Boolean,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onPageChanged: (Int, Float) -> Unit,
    onMiddleTap: () -> Unit,
    onDoubleTap: () -> Unit,
    onHorizontalDrag: (Float) -> Unit,
    onHighlightSelection: (String, Int, Int) -> Unit,
    onBookmarkSelection: (String, Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val bodyStyle = readerBodyStyle(settings, fontFamily, palette)
    val titleStyle = readerChapterTitleStyle(settings, fontFamily, palette)
    val headingStyle = readerHeadingStyle(settings, fontFamily, palette)
    val gap = paragraphSpacing(settings)
    val textMeasurer = rememberTextMeasurer()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val latestOnMiddleTap = rememberUpdatedState(onMiddleTap)
    val latestOnDoubleTap = rememberUpdatedState(onDoubleTap)
    val latestOnHorizontalDrag = rememberUpdatedState(onHorizontalDrag)
    val latestOnPageChanged = rememberUpdatedState(onPageChanged)
    val latestOnPreviousChapter = rememberUpdatedState(onPreviousChapter)
    val latestOnNextChapter = rememberUpdatedState(onNextChapter)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            // System bars (notably the gesture-navigation bar) are part of the safe area: pages
            // must be measured and padded inside it or the last lines sit under the gesture pill.
            .windowInsetsPadding(WindowInsets.systemBars)
    ) {
        val density = LocalDensity.current
        val horizontalPadding = FlowSpacing.lg
        val verticalPadding = 40.dp
        val availableWidth = (maxWidth - horizontalPadding * 2).coerceAtLeast(0.dp)
        val contentWidth = ReaderMetrics.contentWidthDp(availableWidth.value, settings.fontSize).dp
        val contentWidthPx = with(density) { contentWidth.toPx() }
        val pageHeightPx = with(density) {
            (maxHeight - verticalPadding * 2).coerceAtLeast(1.dp).toPx().toInt()
        }
        val indentEnabled = ReaderMetrics.firstLineIndentSp(settings.fontSize, settings.firstLineIndent) > 0f
        val gapPx = with(density) { gap.toPx() }.roundToInt()
        // Rendered spacing per fragment (title bottom padding, heading top+bottom padding,
        // paragraph bottom padding) must be part of the measured height. Previously it was
        // under-measured, so the last lines overflowed the page and disappeared under the
        // navigation bar.
        val titleGapPx = with(density) { FlowSpacing.xl.toPx() }.roundToInt()
        val headingGapPx = with(density) { (FlowSpacing.sm + FlowSpacing.md).toPx() }.roundToInt()
        val imageHeightPx = minOf(
            with(density) { 240.dp.toPx() }.roundToInt(),
            (pageHeightPx - gapPx).coerceAtLeast(1)
        )
        val imageBlockHeightPx = imageHeightPx + gapPx
        val imageHeight = with(density) { imageHeightPx.toDp() }

        fun measureBlock(text: String, indent: Boolean, isTitle: Boolean, isImage: Boolean): Int {
            if (isImage) return imageBlockHeightPx
            val display = buildParagraphContent(text, 0, emptyList(), indent && !isTitle).annotatedString
            val style = when {
                isTitle -> titleStyle
                text.startsWith("## ") -> headingStyle
                else -> bodyStyle
            }
            val result = textMeasurer.measure(
                text = display,
                style = style,
                constraints = androidx.compose.ui.unit.Constraints(maxWidth = contentWidthPx.toInt())
            )
            val extra = when {
                isTitle -> titleGapPx
                text.startsWith("## ") -> headingGapPx
                else -> gapPx
            }
            return result.size.height.toInt() + extra
        }

        val paginator = remember(
            chapter,
            settings,
            contentWidthPx,
            pageHeightPx,
            gapPx,
            titleGapPx,
            headingGapPx,
            imageBlockHeightPx,
            textMeasurer
        ) {
            ChapterPaginator(::measureBlock)
        }

        val blocks = remember(chapter.title, chapter.content, indentEnabled) {
            buildList {
                add(Block(chapter.title, 0, isTitle = true))
                var cumulative = 0
                chapter.content.split("\n\n").forEach { paragraph ->
                    val trimmed = paragraph.trim()
                    val start = cumulative + paragraph.indexOf(trimmed)
                    if (trimmed.isNotBlank()) {
                        when {
                            trimmed.startsWith("[IMG:") && trimmed.endsWith("]") -> {
                                add(Block(trimmed, start, paragraph = false, isImage = true))
                            }
                            trimmed.startsWith("## ") -> add(Block(trimmed, start, isHeading = true, indent = false))
                            else -> add(Block(trimmed, start, indent = indentEnabled))
                        }
                    }
                    cumulative += paragraph.length + 2
                }
            }
        }

        val pages = remember(blocks, paginator, pageHeightPx) {
            // All fragment spacing is already folded into measureBlock above.
            paginator.paginate(blocks, pageHeightPx, gapPx = 0)
        }

        if (pages.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.reader_chapter_empty), color = palette.text.copy(alpha = 0.5f))
            }
            return@BoxWithConstraints
        }

        key(chapterIndex) {
            // A sentinel page on each side turns "swiped past the chapter edge" into a pager state
            // change we can observe. Each sentinel is present only when there is a chapter beyond it,
            // so the outer end of the book has no dead swipe area.
            val startOffset = if (hasPreviousChapter) 1 else 0
            val pageCount = pages.size + startOffset + if (hasNextChapter) 1 else 0
            val nextSentinel = startOffset + pages.size
            val initialPage = startOffset + currentPosition.coerceIn(0, pages.size - 1)
            val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { pageCount })
            // Guards the transition while the next chapter's content is loading: the sentinel stays
            // settled until the chapter changes and the whole pager is rebuilt.
            var boundaryRequested by remember { mutableStateOf(false) }

            LaunchedEffect(currentPosition, pages.size, startOffset) {
                val target = startOffset + currentPosition.coerceIn(0, pages.size - 1)
                if (pagerState.currentPage != target) {
                    if (settings.pageMode == PageMode.SLIDE) {
                        pagerState.animateScrollToPage(target)
                    } else {
                        pagerState.scrollToPage(target)
                    }
                }
            }

            LaunchedEffect(pagerState, pages.size, startOffset) {
                snapshotFlow { pagerState.currentPage }
                    .distinctUntilChanged()
                    .collect { page ->
                        // Ignore the edge sentinels: reporting the chapter's last page while the
                        // pager sits on the next-chapter sentinel would update currentPosition and
                        // launch the scroll-back effect below, yanking the pager off the sentinel
                        // before it can settle and request the adjacent chapter.
                        val contentPage = page - startOffset
                        if (contentPage !in pages.indices) return@collect
                        val fraction = if (pages.size > 1) contentPage.toFloat() / (pages.size - 1) else 0f
                        latestOnPageChanged.value(contentPage, fraction)
                    }
            }

            LaunchedEffect(pagerState, pages.size, startOffset) {
                snapshotFlow { pagerState.settledPage }
                    .distinctUntilChanged()
                    .collect { page ->
                        if (boundaryRequested) return@collect
                        when {
                            hasPreviousChapter && page < startOffset -> {
                                boundaryRequested = true
                                latestOnPreviousChapter.value()
                            }
                            hasNextChapter && page >= nextSentinel -> {
                                boundaryRequested = true
                                latestOnNextChapter.value()
                            }
                        }
                    }
            }

            fun requestChapter(turn: PagedTurn) {
                if (boundaryRequested) return
                when (turn) {
                    PagedTurn.NextChapter -> {
                        boundaryRequested = true
                        latestOnNextChapter.value()
                    }
                    PagedTurn.PreviousChapter -> {
                        boundaryRequested = true
                        latestOnPreviousChapter.value()
                    }
                    else -> Unit
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(settings.gestureSettings, settings.tapZoneRatio, pages.size) {
                        var total = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { total = 0f },
                            onDragEnd = { latestOnHorizontalDrag.value(total) },
                            onHorizontalDrag = { _, delta -> total += delta }
                        )
                    }
                    .pointerInput(
                        settings.gestureSettings,
                        settings.tapZoneRatio,
                        pages.size,
                        startOffset,
                        hasPreviousChapter,
                        hasNextChapter
                    ) {
                        val hasDoubleTap = settings.gestureSettings.doubleTapAction != GestureAction.NONE
                        awaitReaderTaps(
                            onTap = { offset ->
                                val action = ReaderBehavior.tapAction(offset.x, size.width.toFloat(), settings)
                                val currentContentPage = (pagerState.currentPage - startOffset)
                                    .coerceIn(0, pages.size - 1)
                                when (action) {
                                    GestureAction.PREVIOUS_PAGE -> {
                                        when (val turn = pagedBackwardTurn(currentContentPage, hasPreviousChapter)) {
                                            is PagedTurn.Page -> {
                                                scope.launch { pagerState.scrollToPage(startOffset + turn.page) }
                                            }
                                            else -> requestChapter(turn)
                                        }
                                    }
                                    GestureAction.NEXT_PAGE -> {
                                        when (val turn = pagedForwardTurn(currentContentPage, pages.size, hasNextChapter)) {
                                            is PagedTurn.Page -> {
                                                scope.launch { pagerState.scrollToPage(startOffset + turn.page) }
                                            }
                                            else -> requestChapter(turn)
                                        }
                                    }
                                    else -> latestOnMiddleTap.value()
                                }
                            },
                            onDoubleTap = if (hasDoubleTap) {
                                { offset ->
                                    val action = ReaderBehavior.tapAction(offset.x, size.width.toFloat(), settings)
                                    val pageZone = action == GestureAction.PREVIOUS_PAGE ||
                                        action == GestureAction.NEXT_PAGE
                                    if (!pageZone) latestOnDoubleTap.value()
                                    !pageZone
                                }
                            } else {
                                null
                            }
                        )
                    }
            ) { pageIndex ->
                val contentIndex = pageIndex - startOffset
                if (contentIndex in pages.indices) {
                    PageContent(
                        fragments = pages[contentIndex],
                        bodyStyle = bodyStyle,
                        titleStyle = titleStyle,
                        headingStyle = headingStyle,
                        contentWidth = contentWidth,
                        gap = gap,
                        imageHeight = imageHeight,
                        palette = palette,
                        annotations = annotations,
                        onHighlightSelection = onHighlightSelection,
                        onBookmarkSelection = onBookmarkSelection
                    )
                } else {
                    // Sentinel page: an empty chapter-coloured page the swipe can settle on.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(palette.background)
                    )
                }
            }
        }
    }
}

@Composable
private fun PageContent(
    fragments: List<ChapterPaginator.Fragment>,
    bodyStyle: TextStyle,
    titleStyle: TextStyle,
    headingStyle: TextStyle,
    contentWidth: androidx.compose.ui.unit.Dp,
    gap: androidx.compose.ui.unit.Dp,
    imageHeight: androidx.compose.ui.unit.Dp,
    palette: ReaderPalette,
    annotations: List<Annotation>,
    onHighlightSelection: (String, Int, Int) -> Unit,
    onBookmarkSelection: (String, Int, Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = FlowSpacing.lg, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.width(contentWidth)) {
            fragments.forEach { fragment ->
                if (fragment.isTitle) {
                    Text(
                        text = fragment.text,
                        style = titleStyle,
                        modifier = Modifier.padding(bottom = FlowSpacing.xl)
                    )
                } else if (fragment.isHeading) {
                    Text(
                        text = fragment.text.removePrefix("## "),
                        style = headingStyle,
                        modifier = Modifier.padding(top = FlowSpacing.sm, bottom = FlowSpacing.md)
                    )
                } else if (fragment.isImage) {
                    ReaderImage(
                        path = fragment.text.removePrefix("[IMG:").removeSuffix("]"),
                        tint = palette.text,
                        modifier = Modifier
                            .padding(bottom = gap)
                            .height(imageHeight)
                    )
                } else {
                    val fragmentEnd = fragment.paragraphStart + fragment.text.length
                    val fragmentAnnotations = annotations.filter {
                        it.startPosition >= fragment.paragraphStart && it.endPosition <= fragmentEnd
                    }
                    ReaderParagraph(
                        paragraph = fragment.text,
                        paragraphStart = fragment.paragraphStart,
                        annotations = fragmentAnnotations,
                        indent = fragment.indent,
                        bodyStyle = bodyStyle,
                        paragraphGap = gap,
                        palette = palette,
                        onHighlightSelection = onHighlightSelection,
                        onBookmarkSelection = onBookmarkSelection
                    )
                }
            }
        }
    }
}
