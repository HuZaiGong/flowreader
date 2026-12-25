package com.flowreader.app.ui.screenshot

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.flowreader.app.core.designsystem.component.BookCover
import com.flowreader.app.core.designsystem.component.FlowTopBar
import com.flowreader.app.core.designsystem.theme.FlowTheme
import com.flowreader.app.core.designsystem.token.FlowSpacing
import com.flowreader.app.domain.model.AppThemeMode
import com.flowreader.app.domain.model.ColorSource
import com.flowreader.app.ui.FlowShellScaffold
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Visual regression coverage for the real compact/medium shell, including the inset contract
 * fixed in issue #6. Unlike the original two component-only goldens, these capture a `Scaffold`
 * + `TopAppBar` + bottom navigation, a dark theme, large type, RTL and the tablet rail.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
@OptIn(ExperimentalMaterial3Api::class)
class AppShellScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun libraryShellLight() {
        setShellContent(themeMode = AppThemeMode.LIGHT)
        injectSystemBars()
        composeRule.onRoot().captureRoboImage("src/test/snapshots/library_shell_light.png")
    }

    @Test
    fun libraryShellDark() {
        setShellContent(themeMode = AppThemeMode.DARK)
        injectSystemBars()
        composeRule.onRoot().captureRoboImage("src/test/snapshots/library_shell_dark.png")
    }

    @Test
    fun settingsShellLight() {
        composeRule.setContent {
            FlowTheme(themeMode = AppThemeMode.LIGHT, colorSource = ColorSource.BRAND) {
                FlowShellScaffold(bottomBar = { BottomNav() }) {
                    SettingsPreview()
                }
            }
        }
        injectSystemBars()
        composeRule.onRoot().captureRoboImage("src/test/snapshots/settings_shell_light.png")
    }

    @Test
    fun libraryShellLargeFont() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                FlowTheme(themeMode = AppThemeMode.LIGHT, colorSource = ColorSource.BRAND) {
                    FlowShellScaffold(bottomBar = { BottomNav() }) {
                        LibraryPreview()
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/library_shell_large_font.png")
    }

    @Test
    fun libraryShellRtl() {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                FlowTheme(themeMode = AppThemeMode.LIGHT, colorSource = ColorSource.BRAND) {
                    FlowShellScaffold(bottomBar = { BottomNav() }) {
                        LibraryPreview()
                    }
                }
            }
        }
        injectSystemBars()
        composeRule.onRoot().captureRoboImage("src/test/snapshots/library_shell_rtl.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h600dp-420dpi")
    fun tabletNavigationRailLight() {
        composeRule.setContent {
            FlowTheme(themeMode = AppThemeMode.LIGHT, colorSource = ColorSource.BRAND) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        NavigationRail {
                            NavigationRailItem(
                                icon = { Icon(Icons.AutoMirrored.Filled.LibraryBooks, contentDescription = null) },
                                label = { Text("书架") },
                                selected = true,
                                onClick = {}
                            )
                            NavigationRailItem(
                                icon = { Icon(Icons.Default.BarChart, contentDescription = null) },
                                label = { Text("统计") },
                                selected = false,
                                onClick = {}
                            )
                            NavigationRailItem(
                                icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                label = { Text("设置") },
                                selected = false,
                                onClick = {}
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            LibraryPreview()
                        }
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/tablet_navigation_rail_light.png")
    }

    private fun setShellContent(themeMode: AppThemeMode) {
        composeRule.setContent {
            FlowTheme(themeMode = themeMode, colorSource = ColorSource.BRAND) {
                FlowShellScaffold(bottomBar = { BottomNav() }) {
                    LibraryPreview()
                }
            }
        }
    }

    private fun injectSystemBars() {
        composeRule.waitForIdle()
        composeRule.activityRule.scenario.onActivity { activity ->
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, STATUS_BAR_PX, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, NAV_BAR_PX))
                .build()
            val content = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
            ViewCompat.dispatchApplyWindowInsets(content.getChildAt(0), insets)
        }
        composeRule.waitForIdle()
    }

    @Composable
    private fun LibraryPreview() {
        Scaffold(
            topBar = { FlowTopBar(title = "心流阅读", subtitle = "42 本书") }
        ) { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(FlowSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(FlowSpacing.sm)
            ) {
                items(sampleBooks) { (title, author) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FlowSpacing.md)
                    ) {
                        BookCover(
                            title = title,
                            author = author,
                            coverPath = null,
                            modifier = Modifier.size(width = 64.dp, height = 92.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                author,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(FlowSpacing.sm))
                            Text(
                                "已读 42%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    @Composable
    private fun SettingsPreview() {
        Scaffold(
            topBar = { FlowTopBar(title = "设置") }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                Text(
                    "外观",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = FlowSpacing.lg, vertical = FlowSpacing.sm)
                )
                ListItem(
                    headlineContent = { Text("主题模式") },
                    supportingContent = { Text("跟随系统") }
                )
                ListItem(
                    headlineContent = { Text("应用配色") },
                    supportingContent = { Text("靛紫（默认）") }
                )
                ListItem(
                    headlineContent = { Text("语言") },
                    supportingContent = { Text("简体中文") }
                )
                HorizontalDivider()
                Text(
                    "数据",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = FlowSpacing.lg, vertical = FlowSpacing.sm)
                )
                ListItem(
                    headlineContent = { Text("备份与恢复") },
                    supportingContent = { Text("导出或导入书库、进度、标注") }
                )
                ListItem(
                    headlineContent = { Text("局域网传输") },
                    supportingContent = { Text("仅同一局域网设备") }
                )
            }
        }
    }

    @Composable
    private fun BottomNav() {
        NavigationBar {
            NavigationBarItem(
                icon = { Icon(Icons.AutoMirrored.Filled.LibraryBooks, contentDescription = null) },
                label = { Text("书架") },
                selected = true,
                onClick = {}
            )
            NavigationBarItem(
                icon = { Icon(Icons.Default.BarChart, contentDescription = null) },
                label = { Text("统计") },
                selected = false,
                onClick = {}
            )
            NavigationBarItem(
                icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                label = { Text("设置") },
                selected = false,
                onClick = {}
            )
        }
    }

    private companion object {
        const val STATUS_BAR_PX = 63
        const val NAV_BAR_PX = 126

        val sampleBooks = listOf(
            "三体" to "刘慈欣",
            "心流" to "米哈里·契克森米哈赖",
            "人类简史" to "尤瓦尔·赫拉利",
            "断舍离" to "山下英子"
        )
    }
}
