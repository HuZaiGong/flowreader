package com.flowreader.app.ui.screens.reader

import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import android.content.Intent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.flowreader.app.core.designsystem.component.FlowStateHost
import com.flowreader.app.core.designsystem.reader.ReaderPalettes
import com.flowreader.app.core.designsystem.reader.background
import com.flowreader.app.core.designsystem.reader.rememberReaderFontFamily
import com.flowreader.app.core.designsystem.reader.text
import com.flowreader.app.core.designsystem.token.FlowMotion
import com.flowreader.app.core.util.ReaderBehavior
import com.flowreader.app.core.util.ReaderCustomTheme
import com.flowreader.app.util.ShareCardGenerator
import com.flowreader.app.core.util.ReadingProgress
import com.flowreader.app.domain.model.BookFormat
import com.flowreader.app.domain.model.GestureAction
import com.flowreader.app.domain.model.PageMode
import com.flowreader.app.R
import com.flowreader.app.ui.screens.reader.components.AnnotationsDialog
import com.flowreader.app.ui.screens.reader.components.BookmarksDialog
import com.flowreader.app.ui.screens.reader.components.ReaderBackground
import com.flowreader.app.ui.screens.reader.components.ChapterListDialog
import com.flowreader.app.ui.screens.reader.components.ComicReader
import com.flowreader.app.ui.screens.reader.components.GestureGuideDialog
import com.flowreader.app.ui.screens.reader.components.PagedReader
import com.flowreader.app.ui.screens.reader.components.PdfViewer
import com.flowreader.app.ui.screens.reader.components.ReaderContent
import com.flowreader.app.ui.screens.reader.components.ReaderControls
import com.flowreader.app.ui.screens.reader.components.ReaderSettingsSheet
import com.flowreader.app.ui.screens.reader.components.SearchDialog
import com.flowreader.app.ui.screens.reader.components.ShareProgressDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import java.util.Calendar

@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel = hiltViewModel(),
    onBackClick: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val view = LocalView.current
    val settings = uiState.readingSettings
    val defaultBookmarkLabel = stringResource(R.string.reader_bookmark_default)
    var isProgressDragging by remember { mutableStateOf(false) }
    var isProgrammaticScroll by remember { mutableStateOf(false) }
    var showGestureGuide by remember { mutableStateOf(false) }

    // GetContent rather than OpenDocument: no persistable permission is needed because the importer
    // copies the image into filesDir straight away and never touches the content:// uri again.
    val backgroundPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) viewModel.onBackgroundImageSelected(uri) }

    val contentScrollState = rememberScrollState()

    LaunchedEffect(uiState.scrollRequestVersion) {
        if (settings.pageMode == PageMode.PAGED) return@LaunchedEffect
        val target = uiState.currentPosition.coerceAtLeast(0)
        isProgrammaticScroll = true
        try {
            if (settings.pageMode == PageMode.SLIDE) {
                contentScrollState.animateScrollTo(target)
            } else {
                contentScrollState.scrollTo(target)
            }
        } finally {
            isProgrammaticScroll = false
        }
    }

    // Reading starts as soon as the text scrolls; hide the overlay immediately. Programmatic
    // chapter restores above must not count as reading activity.
    LaunchedEffect(contentScrollState, settings.pageMode) {
        if (settings.pageMode == PageMode.PAGED) return@LaunchedEffect
        snapshotFlow { !isProgrammaticScroll && contentScrollState.isScrollInProgress }
            .filter { it }
            .collect { viewModel.hideControls() }
    }

    // Auto night mode is re-evaluated every minute, so 19:00 actually arrives while reading.
    // Before v52 the hour was sampled once during composition and never again.
    val isNightWindow by produceState(
        initialValue = ReaderBehavior.isNightHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)),
        key1 = settings.autoNightMode
    ) {
        while (settings.autoNightMode) {
            value = ReaderBehavior.isNightHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
            delay(60_000L)
        }
    }

    val palette = remember(settings.palette, settings.nightPalette, settings.autoNightMode, isNightWindow,
        settings.customTextColorArgb, settings.customBackgroundColorArgb) {
        val id = if (settings.autoNightMode && isNightWindow) settings.nightPalette else settings.palette
        ReaderCustomTheme.resolve(
            ReaderPalettes.of(id),
            settings.customTextColorArgb,
            settings.customBackgroundColorArgb
        )
    }

    // v52 cleared this dead setting: keepScreenOn was persisted but never applied.
    DisposableEffect(activity, settings.keepScreenOn) {
        val window = activity?.window
        if (window != null) {
            if (settings.keepScreenOn) {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        onDispose {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    DisposableEffect(activity, view, uiState.isImmersiveMode) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (uiState.isImmersiveMode) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            activity?.window?.let { WindowCompat.getInsetsController(it, view).show(WindowInsetsCompat.Type.systemBars()) }
        }
    }

    // Remembered so frequent uiState emissions cannot recreate every reader callback and defeat
    // skipping. The bookmark label reads the latest chapter index at gesture time, not capture time.
    val dispatchGesture: (GestureAction) -> Unit = remember(viewModel) {
        { action ->
            when (action) {
                GestureAction.PREVIOUS_PAGE -> {
                    viewModel.goToPreviousChapter()
                    viewModel.hideControls()
                }
                GestureAction.NEXT_PAGE -> {
                    viewModel.goToNextChapter()
                    viewModel.hideControls()
                }
                GestureAction.TOGGLE_CONTROLS -> viewModel.toggleControls()
                GestureAction.SHOW_SETTINGS -> viewModel.showSettings(true)
                GestureAction.SHOW_BOOKMARKS -> viewModel.showBookmarks(true)
                GestureAction.SHOW_TOC -> viewModel.showChapterList(true)
                GestureAction.ADD_BOOKMARK -> {
                    val chapterIndex = viewModel.uiState.value.currentChapterIndex
                    viewModel.addBookmark("第 ${chapterIndex + 1} 章书签")
                }
                GestureAction.NONE -> Unit
            }
        }
    }

    val fontFamily = rememberReaderFontFamily(settings)
    val shareCardLabel = stringResource(R.string.reader_share_card_chooser)

    // Derived so scroll updates repaint only the progress layer, never the body. PAGED and comic
    // pages publish their fraction from the ViewModel; text scrolling derives it from scrollState.
    // Page fractions must be snapshot state, not a plain ViewModel property read inside the lambda.
    val pageFractionState = viewModel.chapterFractionState.collectAsState()
    val usePageFraction = settings.pageMode == PageMode.PAGED || uiState.book?.format == BookFormat.COMIC
    val chapterFractionState = remember(usePageFraction) {
        derivedStateOf {
            if (usePageFraction) {
                pageFractionState.value
            } else {
                ReadingProgress.scrollFraction(contentScrollState.value, contentScrollState.maxValue)
            }
        }
    }
    val latestSettings = rememberUpdatedState(settings)
    val latestDefaultBookmarkLabel = rememberUpdatedState(defaultBookmarkLabel)

    val onReaderTap: (Offset, Size) -> Unit = remember(viewModel, dispatchGesture) {
        { offset, size ->
            dispatchGesture(ReaderBehavior.tapAction(offset.x, size.width, latestSettings.value))
        }
    }
    val onReaderDoubleTap: () -> Unit = remember(dispatchGesture) {
        { dispatchGesture(latestSettings.value.gestureSettings.doubleTapAction) }
    }
    val onReaderHorizontalDrag: (Float) -> Unit = remember(dispatchGesture) {
        { drag -> dispatchGesture(ReaderBehavior.swipeAction(drag, latestSettings.value)) }
    }
    val onHighlightSelection: (String, Int, Int) -> Unit = remember(viewModel) {
        { text, start, end -> viewModel.addAnnotation(text, start, end) }
    }
    val onBookmarkSelection: (String, Int, Int) -> Unit = remember(viewModel) {
        { text, _, _ -> viewModel.addBookmark(text.ifBlank { latestDefaultBookmarkLabel.value }) }
    }
    val onReaderPositionChanged: (Int) -> Unit = remember(viewModel, chapterFractionState) {
        { position -> viewModel.updatePosition(position, chapterFractionState.value) }
    }
    val onPagedChanged: (Int, Float) -> Unit = remember(viewModel) {
        { page, fraction ->
            val changed = page != viewModel.uiState.value.currentPosition
            viewModel.updatePosition(page, fraction)
            if (changed) viewModel.hideControls()
        }
    }
    val onComicTap: (Offset, Size) -> Unit = remember(viewModel, dispatchGesture) {
        { offset, size -> dispatchGesture(ReaderBehavior.tapAction(offset.x, size.width, latestSettings.value)) }
    }
    val onComicHorizontalDrag: (Float) -> Unit = remember(dispatchGesture) {
        { drag -> dispatchGesture(ReaderBehavior.swipeAction(drag, latestSettings.value)) }
    }
    val onComicPageVisible: (Int) -> Unit = remember(viewModel) {
        { index ->
            val changed = index != viewModel.uiState.value.currentChapterIndex
            viewModel.setCurrentComicPage(index)
            if (changed) viewModel.hideControls()
        }
    }
    val onComicPositionChanged: (Int) -> Unit = remember(viewModel) {
        { position ->
            val total = viewModel.uiState.value.chapters.size
            val fraction = if (total > 1) position.toFloat() / (total - 1) else 0f
            viewModel.updatePosition(position, fraction)
        }
    }

    val controlsVisible = uiState.showControls && uiState.error == null && !uiState.isLoading
    val controlsAutoHidePaused = isProgressDragging || showGestureGuide ||
        uiState.showChapterList || uiState.showSearch || uiState.showSettings ||
        uiState.showAnnotations || uiState.showBookmarks || uiState.shareText != null

    // Per issue #9 the bars appear on entry, then get out of the way while reading. Any dialog or
    // slider drag pauses the countdown; leaving one restarts it in full. The overflow menu is not a
    // pause: keeping it open must not pin the control bar on screen forever.
    ReaderControlsAutoHideEffect(
        visible = controlsVisible,
        paused = controlsAutoHidePaused,
        onAutoHide = { viewModel.hideControls() }
    )

    val toggleControlsLabel = stringResource(R.string.reader_toggle_controls)
    ReaderBackground(
        palette = palette,
        backgroundImagePath = uiState.readingSettings.backgroundImagePath,
        scrimAlpha = uiState.readingSettings.backgroundScrimAlpha,
        modifier = Modifier
            .fillMaxSize()
            // TalkBack custom action: body double-tap toggles the control bar.
            .semantics {
                onClick(label = toggleControlsLabel) {
                    viewModel.toggleControls()
                    true
                }
            }
    ) {
        FlowStateHost(
            isLoading = uiState.isLoading,
            isEmpty = uiState.currentChapter == null && uiState.error == null && !uiState.isLoading,
            error = uiState.error,
            emptyTitle = stringResource(R.string.reader_chapter_empty),
            onRetry = { viewModel.retryLoadBook() },
            onDismissError = onBackClick,
            contentColor = palette.text
        ) {
            val chapter = uiState.currentChapter
            val book = uiState.book
            if (chapter != null) {
                if (book != null && book.format == BookFormat.COMIC) {
                    ComicReader(
                        chapters = uiState.chapters,
                        currentChapterIndex = uiState.currentChapterIndex,
                        settings = settings,
                        palette = palette,
                        onTap = onComicTap,
                        onHorizontalDrag = onComicHorizontalDrag,
                        onPageVisible = onComicPageVisible,
                        onPositionChanged = onComicPositionChanged
                    )
                } else if (book != null && book.format == BookFormat.PDF) {
                    PdfViewer(
                        filePath = book.filePath,
                        currentPage = uiState.currentChapterIndex,
                        textColor = palette.text,
                        backgroundColor = palette.background,
                        annotations = uiState.annotations.filter { it.chapterIndex == uiState.currentChapterIndex },
                        onAddPdfAnnotation = { page, x0, y0, x1, y1 ->
                            viewModel.addPdfAnnotation(page, x0, y0, x1, y1)
                        },
                        onPageChange = { viewModel.goToChapter(it) }
                    )
                } else if (settings.pageMode == PageMode.PAGED) {
                    PagedReader(
                        chapter = chapter,
                        chapterIndex = uiState.currentChapterIndex,
                        settings = settings,
                        palette = palette,
                        fontFamily = fontFamily,
                        annotations = uiState.annotations,
                        currentPosition = uiState.currentPosition,
                        hasPreviousChapter = uiState.currentChapterIndex > 0,
                        hasNextChapter = uiState.currentChapterIndex < uiState.chapters.size - 1,
                        onPreviousChapter = remember(dispatchGesture) {
                            { dispatchGesture(GestureAction.PREVIOUS_PAGE) }
                        },
                        onNextChapter = remember(dispatchGesture) {
                            { dispatchGesture(GestureAction.NEXT_PAGE) }
                        },
                        onPageChanged = onPagedChanged,
                        onMiddleTap = remember(viewModel) { { viewModel.toggleControls() } },
                        onDoubleTap = onReaderDoubleTap,
                        onHorizontalDrag = onReaderHorizontalDrag,
                        onHighlightSelection = onHighlightSelection,
                        onBookmarkSelection = onBookmarkSelection
                    )
                } else {
                    ReaderContent(
                        chapter = chapter,
                        settings = settings,
                        palette = palette,
                        fontFamily = fontFamily,
                        scrollState = contentScrollState,
                        annotations = uiState.annotations,
                        onTap = onReaderTap,
                        onDoubleTap = onReaderDoubleTap,
                        onHorizontalDrag = onReaderHorizontalDrag,
                        onHighlightSelection = onHighlightSelection,
                        onBookmarkSelection = onBookmarkSelection,
                        onPositionChanged = onReaderPositionChanged
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(FlowMotion.QUICK_MS)) + slideInVertically(tween(FlowMotion.QUICK_MS)) { -it / 4 },
            exit = fadeOut(tween(FlowMotion.QUICK_MS)) + slideOutVertically(tween(FlowMotion.QUICK_MS)) { -it / 4 }
        ) {
            val chapters = uiState.chapters
            val currentChapterIndex = uiState.currentChapterIndex
            ReaderControls(
                bookTitle = uiState.book?.title ?: "",
                chapterTitle = uiState.currentChapter?.title ?: "",
                currentChapter = currentChapterIndex + 1,
                totalChapters = chapters.size,
                progressProvider = {
                    ReadingProgress.fraction(currentChapterIndex, chapterFractionState.value, chapters.size)
                },
                isTtsPlaying = uiState.isTtsPlaying,
                palette = palette,
                chapterTitleAt = { fraction ->
                    val index = ReadingProgress.chapterAt(fraction, chapters.size)
                    chapters.getOrNull(index)?.title ?: "第 ${index + 1} 章"
                },
                onBackClick = onBackClick,
                onChapterClick = { viewModel.showChapterList(true) },
                onBookmarkClick = { viewModel.showBookmarks(true) },
                onTtsClick = { viewModel.toggleTts() },
                onAnnotationClick = { viewModel.showAnnotations(true) },
                onSearchClick = { viewModel.showSearch(true) },
                onImmersiveClick = { viewModel.toggleImmersiveMode() },
                onShareClick = { viewModel.shareProgress() },
                onGestureGuideClick = { showGestureGuide = true },
                onSettingsClick = { viewModel.showSettings(true) },
                onProgressCommit = { viewModel.goToProgress(it) },
                onProgressDraggingChange = { isProgressDragging = it }
            )
        }

        if (uiState.showChapterList) {
            ChapterListDialog(
                chapters = uiState.chapters,
                currentChapter = uiState.currentChapterIndex,
                onChapterSelect = { viewModel.goToChapter(it) },
                onDismiss = { viewModel.showChapterList(false) },
                textColor = palette.text,
                backgroundColor = palette.background
            )
        }

        if (uiState.showSearch) {
            SearchDialog(
                query = uiState.searchQuery,
                results = uiState.searchResults,
                isSearching = uiState.isSearching,
                hasSearched = uiState.hasSearched,
                onQueryChange = { viewModel.updateSearchQuery(it) },
                onSearch = { viewModel.searchInBook() },
                onResultClick = { viewModel.goToSearchResult(it) },
                onDismiss = { viewModel.showSearch(false) }
            )
        }

        if (showGestureGuide) {
            GestureGuideDialog(
                gestureSettings = settings.gestureSettings,
                onDismiss = { showGestureGuide = false }
            )
        }

        if (uiState.showSettings) {
            ReaderSettingsSheet(
                settings = settings,
                onSettingsChange = { viewModel.updateReadingSettings(it) },
                onPickBackgroundImage = { backgroundPickerLauncher.launch("image/*") },
                onClearBackgroundImage = { viewModel.clearBackgroundImage() },
                onDismiss = { viewModel.showSettings(false) }
            )
        }

        if (uiState.showAnnotations) {
            AnnotationsDialog(
                annotations = uiState.annotations.filter { it.chapterIndex == uiState.currentChapterIndex },
                onAnnotationSelect = { annotation -> viewModel.goToChapter(annotation.chapterIndex) },
                onAnnotationDelete = { annotation -> viewModel.deleteAnnotation(annotation) },
                onAnnotationNoteUpdate = { id, note -> viewModel.updateAnnotationNote(id, note) },
                onDismiss = { viewModel.showAnnotations(false) },
                textColor = palette.text,
                backgroundColor = palette.background
            )
        }

        if (uiState.showBookmarks) {
            BookmarksDialog(
                bookmarks = uiState.bookmarks,
                currentChapterIndex = uiState.currentChapterIndex,
                onBookmarkSelect = { viewModel.goToBookmark(it) },
                onBookmarkDelete = { viewModel.deleteBookmark(it) },
                onDismiss = { viewModel.showBookmarks(false) },
                textColor = palette.text,
                backgroundColor = palette.background
            )
        }

        uiState.shareText?.let { shareText ->
            ShareProgressDialog(
                shareText = shareText,
                onDismiss = { viewModel.clearShareText() },
                onShare = { intent ->
                    context.startActivity(intent)
                    viewModel.clearShareText()
                },
                onShareCard = {
                    val book = uiState.book ?: run { viewModel.clearShareText(); return@ShareProgressDialog }
                    val progress = ReadingProgress.fraction(
                        uiState.currentChapterIndex,
                        chapterFractionState.value,
                        uiState.chapters.size
                    )
                    val percent = if (progress.isFinite()) (progress * 100).toInt() else 0
                    val card = ShareCardGenerator.generate(
                        cacheDir = context.cacheDir,
                        bookTitle = book.title,
                        chapterTitle = uiState.currentChapter?.title ?: "",
                        progressPercent = percent,
                        backgroundArgb = palette.backgroundArgb,
                        textArgb = palette.textArgb,
                        accentArgb = palette.textArgb
                    )
                    val uri = androidx.core.content.FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        card
                    )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, shareCardLabel))
                    viewModel.clearShareText()
                }
            )
        }
    }
}

/** How long the reader control overlay stays visible after it appears. */
internal const val READER_CONTROLS_AUTO_HIDE_MS = 3_000L

/**
 * Auto-hides the reader controls after [delayMs] while [visible] and not [paused]. Changing
 * [paused] or [visible] restarts the countdown, so closing a dialog or releasing the progress
 * slider gives the reader a fresh window before the bars disappear. [onAutoHide] is observed
 * through [rememberUpdatedState] so an unstable callback cannot restart the timer on recomposition.
 */
@Composable
internal fun ReaderControlsAutoHideEffect(
    visible: Boolean,
    paused: Boolean,
    onAutoHide: () -> Unit,
    delayMs: Long = READER_CONTROLS_AUTO_HIDE_MS
) {
    val latestOnAutoHide = rememberUpdatedState(onAutoHide)
    LaunchedEffect(visible, paused, delayMs) {
        if (visible && !paused) {
            delay(delayMs)
            latestOnAutoHide.value()
        }
    }
}
