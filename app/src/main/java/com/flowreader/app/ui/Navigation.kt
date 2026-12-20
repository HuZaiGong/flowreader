package com.flowreader.app.ui

import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.flowreader.app.R
import com.flowreader.app.core.designsystem.theme.FlowLocaleProvider
import com.flowreader.app.core.designsystem.theme.FlowTheme
import com.flowreader.app.core.designsystem.token.FlowMotion
import com.flowreader.app.ui.screens.bookdetail.BookDetailScreen
import com.flowreader.app.ui.screens.library.LibraryScreen
import com.flowreader.app.ui.screens.notes.NotesScreen
import com.flowreader.app.ui.screens.opds.OpdsScreen
import com.flowreader.app.ui.screens.reader.ReaderScreen
import com.flowreader.app.ui.screens.search.SearchScreen
import com.flowreader.app.ui.screens.readinglist.ReadingListsScreen
import com.flowreader.app.ui.screens.settings.SettingsScreen
import com.flowreader.app.ui.screens.stats.StatsScreen
import com.flowreader.app.ui.screens.wheel.WheelScreen

/**
 * Route titles are resource ids, not literals: the bottom bar has to follow the v53 in-app
 * language switch, and a `String` baked into a sealed object would freeze at first composition.
 */
sealed class Screen(val route: String, @StringRes val titleRes: Int, val icon: ImageVector? = null) {
    object Library : Screen("library", R.string.library_title, Icons.AutoMirrored.Filled.LibraryBooks)
    object Stats : Screen("stats", R.string.stats_title, Icons.Default.BarChart)
    object Settings : Screen("settings", R.string.settings_title, Icons.Default.Settings)

    /** Secondary destination since v52 — the wheel is a side tool, not a reading surface. */
    object Wheel : Screen("wheel", R.string.library_wheel)

    /** Secondary destinations added in v53, all reached from the library overflow. */
    object Notes : Screen("notes", R.string.notes_title)
    object ReadingLists : Screen("reading_lists", R.string.reading_lists_title)
    object Opds : Screen("opds", R.string.opds_title)

    object Search : Screen("search?query={query}", R.string.search_title) {
        fun createRoute(query: String = "") =
            if (query.isBlank()) "search" else "search?query=${android.net.Uri.encode(query)}"
    }

    object BookDetail : Screen("book_detail/{bookId}", R.string.book_detail_title) {
        fun createRoute(bookId: Long) = "book_detail/$bookId"
    }

    object Reader : Screen("reader/{bookId}?chapterIndex={chapterIndex}", R.string.reader_title) {
        fun createRoute(bookId: Long, chapterIndex: Int = -1) =
            if (chapterIndex >= 0) "reader/$bookId?chapterIndex=$chapterIndex" else "reader/$bookId"
    }
}

private val bottomNavItems = listOf(Screen.Library, Screen.Stats, Screen.Settings)
private val BOTTOM_NAV_ROUTES = bottomNavItems.map { it.route }.toSet()

/** Material guidance: 600dp is the compact/medium breakpoint (rail instead of bottom bar). */
private const val MEDIUM_MIN_WIDTH_DP = 600

@Composable
fun FlowReaderNavHost(
    initialImportUri: android.net.Uri? = null,
    viewModel: AppShellViewModel = hiltViewModel()
) {
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val showBottomBar = bottomNavItems.any { screen ->
        currentDestination?.hierarchy?.any { it.route == screen.route } == true
    }

    val screenWidthDp = LocalConfiguration.current.screenWidthDp

    FlowLocaleProvider(languageTag = appSettings.language.tag) {
        FlowTheme(
            themeMode = appSettings.themeMode,
            colorSource = appSettings.colorSource,
            colorPreset = appSettings.colorPreset,
            customSeedArgb = appSettings.customSeedArgb
        ) {
            if (screenWidthDp >= MEDIUM_MIN_WIDTH_DP) {
                // Medium / expanded (v55): a navigation rail keeps the reading surface wide.
                Row(modifier = Modifier.fillMaxSize()) {
                    if (showBottomBar) {
                        NavigationRail(
                            modifier = Modifier
                        ) {
                            bottomNavItems.forEach { screen ->
                                NavigationRailItem(
                                    icon = { screen.icon?.let { Icon(it, contentDescription = null) } },
                                    label = { Text(stringResource(screen.titleRes)) },
                                    selected = currentDestination?.hierarchy?.any { it.route == screen.route } == true,
                                    onClick = {
                                        navController.navigate(screen.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                )
                            }
                        }
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        FlowNavHost(navController, initialImportUri)
                    }
                }
            } else {
                FlowShellScaffold(
                    bottomBar = {
                        if (showBottomBar) {
                            NavigationBar {
                                bottomNavItems.forEach { screen ->
                                    NavigationBarItem(
                                        icon = { screen.icon?.let { Icon(it, contentDescription = null) } },
                                        label = { Text(stringResource(screen.titleRes)) },
                                        selected = currentDestination?.hierarchy?.any { it.route == screen.route } == true,
                                        onClick = {
                                            navController.navigate(screen.route) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                ) {
                    FlowNavHost(navController, initialImportUri)
                }
            }
        }
    }
}

/**
 * Compact-layout shell: bottom navigation plus the nav-host content.
 *
 * The window-inset contract lives here, and it is the fix for issue #6. Every screen below
 * carries its own `Scaffold` + `TopAppBar`, and a `TopAppBar` already applies the status-bar
 * inset itself. With the default [ScaffoldDefaults.contentWindowInsets] this shell padded the
 * status bar away *and* left the inset unconsumed, so each screen's `TopAppBar` applied it a
 * second time: one extra status-bar band of blank space above every title, and the same
 * doubling on the navigation bar, which is what truncated content at the bottom.
 *
 * Zero insets here plus [consumeWindowInsets] means each inset is applied exactly once, by the
 * screen — and app bars draw under the transparent status bar, which is what `enableEdgeToEdge()`
 * in `MainActivity` was always for. [consumeWindowInsets] is still required for the bottom: the
 * padding the shell spends there is the measured `NavigationBar` height, which already contains
 * the navigation-bar inset, so screens must not add it again.
 *
 * Guarded by `ShellWindowInsetsTest`; keep the two in sync.
 */
@Composable
internal fun FlowShellScaffold(
    bottomBar: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = bottomBar
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues)
        ) {
            content()
        }
    }
}

@Composable
private fun FlowNavHost(
    navController: androidx.navigation.NavHostController,
    initialImportUri: android.net.Uri? = null
) {
    NavHost(
        navController = navController,
        startDestination = Screen.Library.route,
        enterTransition = {
            val quickTab = initialState.destination.route in BOTTOM_NAV_ROUTES &&
                targetState.destination.route in BOTTOM_NAV_ROUTES
            if (quickTab) {
                fadeIn(animationSpec = tween(FlowMotion.QUICK_MS, easing = FlowMotion.standard))
            } else {
                fadeIn(animationSpec = tween(FlowMotion.STANDARD_MS, easing = FlowMotion.standard)) +
                    slideInHorizontally(
                        animationSpec = tween(FlowMotion.STANDARD_MS, easing = FlowMotion.standard),
                        initialOffsetX = { it / 24 }
                    )
            }
        },
        exitTransition = {
            val quickTab = initialState.destination.route in BOTTOM_NAV_ROUTES &&
                targetState.destination.route in BOTTOM_NAV_ROUTES
            if (quickTab) {
                fadeOut(animationSpec = tween(FlowMotion.QUICK_MS, easing = FlowMotion.standard))
            } else {
                fadeOut(animationSpec = tween(FlowMotion.STANDARD_MS, easing = FlowMotion.standard)) +
                    slideOutHorizontally(
                        animationSpec = tween(FlowMotion.STANDARD_MS, easing = FlowMotion.standard),
                        targetOffsetX = { -it / 24 }
                    )
            }
        }
    ) {
        composable(Screen.Library.route) {
            LibraryScreen(
                initialImportUri = initialImportUri,
                onSearchClick = { navController.navigate(Screen.Search.createRoute()) },
                onBookClick = { bookId ->
                    navController.navigate(Screen.BookDetail.createRoute(bookId))
                },
                onContinueReading = { bookId ->
                    navController.navigate(Screen.Reader.createRoute(bookId))
                },
                onSettingsClick = { navController.navigate(Screen.Settings.route) },
                onWheelClick = { navController.navigate(Screen.Wheel.route) },
                onNotesClick = { navController.navigate(Screen.Notes.route) },
                onReadingListsClick = { navController.navigate(Screen.ReadingLists.route) },
                onOpdsClick = { navController.navigate(Screen.Opds.route) }
            )
        }

        composable(Screen.Stats.route) {
            StatsScreen()
        }

        composable(
            route = Screen.Search.route,
            arguments = listOf(
                navArgument("query") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) { backStackEntry ->
            val query = backStackEntry.arguments?.getString("query").orEmpty()
            SearchScreen(
                initialQuery = query,
                onBackClick = { navController.popBackStack() },
                onBookClick = { bookId ->
                    navController.navigate(Screen.BookDetail.createRoute(bookId))
                },
                onChapterClick = { bookId, chapterIndex ->
                    navController.navigate(Screen.Reader.createRoute(bookId, chapterIndex))
                }
            )
        }

        composable(Screen.Wheel.route) {
            WheelScreen(onBackClick = { navController.popBackStack() })
        }

        composable(Screen.Notes.route) {
            NotesScreen(
                onBackClick = { navController.popBackStack() },
                onOpenPassage = { bookId, chapterIndex ->
                    navController.navigate(Screen.Reader.createRoute(bookId, chapterIndex))
                }
            )
        }

        composable(Screen.ReadingLists.route) {
            ReadingListsScreen(
                onBackClick = { navController.popBackStack() },
                onOpenBook = { bookId ->
                    navController.navigate(Screen.BookDetail.createRoute(bookId))
                }
            )
        }

        composable(Screen.Opds.route) {
            OpdsScreen(onBackClick = { navController.popBackStack() })
        }

        composable(
            route = Screen.BookDetail.route,
            arguments = listOf(
                navArgument("bookId") { type = NavType.LongType }
            )
        ) { backStackEntry ->
            val bookId = backStackEntry.arguments?.getLong("bookId") ?: 0L
            BookDetailScreen(
                bookId = bookId,
                onBackClick = { navController.popBackStack() },
                onReadClick = { id, chapterIndex ->
                    navController.navigate(Screen.Reader.createRoute(id, chapterIndex))
                }
            )
        }

        composable(
            route = Screen.Reader.route,
            arguments = listOf(
                navArgument("bookId") { type = NavType.LongType },
                navArgument("chapterIndex") {
                    type = NavType.IntType
                    defaultValue = -1
                }
            )
        ) {
            ReaderScreen(onBackClick = { navController.popBackStack() })
        }

        composable(Screen.Settings.route) {
            SettingsScreen()
        }
    }
}
