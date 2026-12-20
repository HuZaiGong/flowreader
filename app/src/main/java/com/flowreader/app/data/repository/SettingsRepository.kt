package com.flowreader.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.flowreader.app.core.util.ColorSpaces
import com.flowreader.app.core.util.ReaderBackgroundImage
import com.flowreader.app.core.util.SearchHistory
import com.flowreader.app.domain.model.AppColorPreset
import com.flowreader.app.domain.model.AppLanguage
import com.flowreader.app.domain.model.AppSettings
import com.flowreader.app.domain.model.AppThemeMode
import com.flowreader.app.domain.model.ColorSource
import com.flowreader.app.domain.model.GestureAction
import com.flowreader.app.domain.model.GestureSettings
import com.flowreader.app.domain.model.LibraryViewMode
import com.flowreader.app.domain.model.PageMode
import com.flowreader.app.domain.model.ReaderFontFamily
import com.flowreader.app.domain.model.ReaderPaletteId
import com.flowreader.app.domain.model.ReadingSettings
import com.flowreader.app.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retry
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

internal val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : SettingsRepository {
    private object PreferencesKeys {
        val THEME = stringPreferencesKey(SettingsRepository.THEME_KEY)
        val COLOR_SOURCE = stringPreferencesKey("color_source")
        val COLOR_PRESET = stringPreferencesKey("color_preset")
        val CUSTOM_SEED_COLOR = longPreferencesKey("custom_seed_color")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val FONT_SIZE = intPreferencesKey("font_size")
        val LINE_SPACING = floatPreferencesKey("line_spacing")
        val PARAGRAPH_SPACING = floatPreferencesKey("paragraph_spacing")
        val FIRST_LINE_INDENT = booleanPreferencesKey("first_line_indent")
        val FONT_FAMILY = stringPreferencesKey("font_family")
        val READER_PALETTE = stringPreferencesKey("reader_theme")
        val READER_NIGHT_PALETTE = stringPreferencesKey("reader_night_palette")
        val PAGE_MODE = stringPreferencesKey("page_mode")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val SCREEN_TIMEOUT_MINUTES = intPreferencesKey("screen_timeout_minutes")
        val EYE_PROTECTION_INTERVAL_MINUTES = intPreferencesKey("eye_protection_interval_minutes")
        val AUTO_NIGHT_MODE = booleanPreferencesKey("auto_night_mode")
        val TAP_ZONE_RATIO = floatPreferencesKey("tap_zone_ratio")
        val READING_REMINDER_ENABLED = booleanPreferencesKey("reading_reminder_enabled")
        val READING_REMINDER_HOUR = intPreferencesKey("reading_reminder_hour")
        val READING_REMINDER_MINUTE = intPreferencesKey("reading_reminder_minute")
        val WIDGET_BOOK_TITLE = stringPreferencesKey("widget_book_title")
        val WIDGET_PROGRESS_PERCENT = intPreferencesKey("widget_progress_percent")
        val SEARCH_HISTORY = stringPreferencesKey("search_history")
        val DAILY_READING_GOAL_MINUTES = intPreferencesKey("daily_reading_goal_minutes")
        val WEEKLY_READING_GOAL_MINUTES = intPreferencesKey("weekly_reading_goal_minutes")
        val MONTHLY_READING_GOAL_MINUTES = intPreferencesKey("monthly_reading_goal_minutes")
        val GESTURE_LEFT_TAP = stringPreferencesKey("gesture_left_tap")
        val GESTURE_MIDDLE_TAP = stringPreferencesKey("gesture_middle_tap")
        val GESTURE_RIGHT_TAP = stringPreferencesKey("gesture_right_tap")
        val GESTURE_SWIPE_LEFT = stringPreferencesKey("gesture_swipe_left")
        val GESTURE_SWIPE_RIGHT = stringPreferencesKey("gesture_swipe_right")
        val GESTURE_DOUBLE_TAP = stringPreferencesKey("gesture_double_tap")
        val GESTURE_LONG_PRESS = stringPreferencesKey("gesture_long_press")
        val GESTURE_EDGE_ENABLED = booleanPreferencesKey("gesture_edge_enabled")
        val GESTURE_LEFT_EDGE_WIDTH = intPreferencesKey("gesture_left_edge_width")
        val GESTURE_RIGHT_EDGE_WIDTH = intPreferencesKey("gesture_right_edge_width")
        val CUSTOM_FONT_PATH = stringPreferencesKey("custom_font_path")
        val LIBRARY_VIEW_MODE = stringPreferencesKey("library_view_mode")
        val CUSTOM_TEXT_COLOR = longPreferencesKey("reader_custom_text_color")
        val CUSTOM_BACKGROUND_COLOR = longPreferencesKey("reader_custom_background_color")
        val READER_BACKGROUND_PATH = stringPreferencesKey("reader_background_path")
        val READER_BACKGROUND_SCRIM = floatPreferencesKey("reader_background_scrim")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    }

    private fun readGestureSettings(preferences: Preferences): GestureSettings {
        val defaults = GestureSettings()
        return GestureSettings(
            leftTapAction = GestureAction.fromStoredName(preferences[PreferencesKeys.GESTURE_LEFT_TAP], defaults.leftTapAction),
            middleTapAction = GestureAction.fromStoredName(preferences[PreferencesKeys.GESTURE_MIDDLE_TAP], defaults.middleTapAction),
            rightTapAction = GestureAction.fromStoredName(preferences[PreferencesKeys.GESTURE_RIGHT_TAP], defaults.rightTapAction),
            swipeLeftAction = GestureAction.fromStoredName(preferences[PreferencesKeys.GESTURE_SWIPE_LEFT], defaults.swipeLeftAction),
            swipeRightAction = GestureAction.fromStoredName(preferences[PreferencesKeys.GESTURE_SWIPE_RIGHT], defaults.swipeRightAction),
            doubleTapAction = GestureAction.fromStoredName(preferences[PreferencesKeys.GESTURE_DOUBLE_TAP], defaults.doubleTapAction),
            longPressAction = GestureAction.fromStoredName(preferences[PreferencesKeys.GESTURE_LONG_PRESS], defaults.longPressAction),
            edgeGestureEnabled = preferences[PreferencesKeys.GESTURE_EDGE_ENABLED] ?: defaults.edgeGestureEnabled,
            leftEdgeWidth = (preferences[PreferencesKeys.GESTURE_LEFT_EDGE_WIDTH] ?: defaults.leftEdgeWidth).coerceIn(0, 45),
            rightEdgeWidth = (preferences[PreferencesKeys.GESTURE_RIGHT_EDGE_WIDTH] ?: defaults.rightEdgeWidth).coerceIn(0, 45)
        )
    }

    private fun readReadingSettings(preferences: Preferences): ReadingSettings {
        val palette = ReaderPaletteId.fromStoredName(preferences[PreferencesKeys.READER_PALETTE], ReaderPaletteId.PAPER)
        return ReadingSettings(
            fontSize = (preferences[PreferencesKeys.FONT_SIZE] ?: 18).coerceIn(12, 32),
            lineSpacing = (preferences[PreferencesKeys.LINE_SPACING] ?: 1.5f).coerceIn(1.0f, 2.5f),
            paragraphSpacing = ReadingSettings.normalizeParagraphSpacing(preferences[PreferencesKeys.PARAGRAPH_SPACING] ?: 1.0f),
            firstLineIndent = preferences[PreferencesKeys.FIRST_LINE_INDENT] ?: true,
            fontFamily = ReaderFontFamily.fromStoredName(preferences[PreferencesKeys.FONT_FAMILY]),
            customFontPath = preferences[PreferencesKeys.CUSTOM_FONT_PATH],
            palette = palette,
            nightPalette = ReaderPaletteId.fromStoredName(
                preferences[PreferencesKeys.READER_NIGHT_PALETTE],
                ReaderPaletteId.NIGHT
            ).takeIf { it.isDark } ?: ReaderPaletteId.NIGHT,
            pageMode = PageMode.fromStoredName(preferences[PreferencesKeys.PAGE_MODE]),
            keepScreenOn = preferences[PreferencesKeys.KEEP_SCREEN_ON] ?: true,
            screenTimeoutMinutes = preferences[PreferencesKeys.SCREEN_TIMEOUT_MINUTES] ?: 0,
            eyeProtectionIntervalMinutes = preferences[PreferencesKeys.EYE_PROTECTION_INTERVAL_MINUTES] ?: 20,
            autoNightMode = preferences[PreferencesKeys.AUTO_NIGHT_MODE] ?: false,
            tapZoneRatio = (preferences[PreferencesKeys.TAP_ZONE_RATIO] ?: 0.3f).coerceIn(0.1f, 0.45f),
            customTextColorArgb = preferences[PreferencesKeys.CUSTOM_TEXT_COLOR],
            customBackgroundColorArgb = preferences[PreferencesKeys.CUSTOM_BACKGROUND_COLOR],
            backgroundImagePath = preferences[PreferencesKeys.READER_BACKGROUND_PATH],
            // Clamped on read as well as on write: a value persisted by an older build (or an
            // interrupted write) must not be able to render text over a bare image.
            backgroundScrimAlpha = ReaderBackgroundImage.clampScrimAlpha(
                preferences[PreferencesKeys.READER_BACKGROUND_SCRIM] ?: ReaderBackgroundImage.DEFAULT_SCRIM_ALPHA
            ),
            gestureSettings = readGestureSettings(preferences)
        )
    }

    override val appSettings: Flow<AppSettings> = context.dataStore.data
        .retry(3) { it is IOException }
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            AppSettings(
                themeMode = AppThemeMode.fromStoredName(preferences[PreferencesKeys.THEME]),
                colorSource = ColorSource.fromStoredName(preferences[PreferencesKeys.COLOR_SOURCE]),
                colorPreset = AppColorPreset.fromStoredName(preferences[PreferencesKeys.COLOR_PRESET]),
                // Forced opaque on read as well as on write: a value persisted with a stale alpha
                // would make every generated role translucent, and the contrast math assumes opaque.
                customSeedArgb = preferences[PreferencesKeys.CUSTOM_SEED_COLOR]
                    ?.let { ColorSpaces.OPAQUE_ALPHA or (it and 0xFFFFFF) },
                language = AppLanguage.fromStoredName(preferences[PreferencesKeys.APP_LANGUAGE]),
                defaultReadingSettings = readReadingSettings(preferences),
                readingReminderEnabled = preferences[PreferencesKeys.READING_REMINDER_ENABLED] ?: false,
                readingReminderHour = preferences[PreferencesKeys.READING_REMINDER_HOUR] ?: 20,
                readingReminderMinute = preferences[PreferencesKeys.READING_REMINDER_MINUTE] ?: 0
            )
        }
        // The preference file also holds widget snapshots and search history, none of which belong
        // to AppSettings; DataStore emits for those writes too, so collapse unchanged projections.
        .distinctUntilChanged()

    override suspend fun updateThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.THEME] = mode.name
        }
    }

    override suspend fun updateColorSource(source: ColorSource) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.COLOR_SOURCE] = source.name
        }
    }

    // Both writers below set COLOR_SOURCE in the same edit{} as their own key. Two separate writes
    // would emit an intermediate AppSettings — the new source with the old color — and the theme
    // recomposes off that flow, so the app would visibly flash the previous scheme.
    override suspend fun updateColorPreset(preset: AppColorPreset) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.COLOR_PRESET] = preset.name
            preferences[PreferencesKeys.COLOR_SOURCE] = ColorSource.BRAND.name
        }
    }

    override suspend fun updateCustomSeedColor(argb: Long?) {
        context.dataStore.edit { preferences ->
            if (argb != null) {
                preferences[PreferencesKeys.CUSTOM_SEED_COLOR] = ColorSpaces.OPAQUE_ALPHA or (argb and 0xFFFFFF)
                preferences[PreferencesKeys.COLOR_SOURCE] = ColorSource.CUSTOM.name
            } else {
                // Clearing the seed must also leave CUSTOM, otherwise the source would silently
                // render the preset while the UI still reports 自定义.
                preferences.remove(PreferencesKeys.CUSTOM_SEED_COLOR)
                preferences[PreferencesKeys.COLOR_SOURCE] = ColorSource.BRAND.name
            }
        }
    }

    override suspend fun updateLanguage(language: AppLanguage) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.APP_LANGUAGE] = language.name
        }
    }

    override suspend fun updateReadingSettings(settings: ReadingSettings) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.FONT_SIZE] = settings.fontSize
            preferences[PreferencesKeys.LINE_SPACING] = settings.lineSpacing
            preferences[PreferencesKeys.PARAGRAPH_SPACING] = settings.paragraphSpacing
            preferences[PreferencesKeys.FIRST_LINE_INDENT] = settings.firstLineIndent
            preferences[PreferencesKeys.FONT_FAMILY] = settings.fontFamily.name
            preferences[PreferencesKeys.READER_PALETTE] = settings.palette.name
            preferences[PreferencesKeys.READER_NIGHT_PALETTE] = settings.nightPalette.name
            preferences[PreferencesKeys.PAGE_MODE] = settings.pageMode.name
            preferences[PreferencesKeys.KEEP_SCREEN_ON] = settings.keepScreenOn
            preferences[PreferencesKeys.SCREEN_TIMEOUT_MINUTES] = settings.screenTimeoutMinutes
            preferences[PreferencesKeys.EYE_PROTECTION_INTERVAL_MINUTES] = settings.eyeProtectionIntervalMinutes
            preferences[PreferencesKeys.AUTO_NIGHT_MODE] = settings.autoNightMode
            preferences[PreferencesKeys.TAP_ZONE_RATIO] = settings.tapZoneRatio
            val customTextColor = settings.customTextColorArgb
            if (customTextColor != null) {
                preferences[PreferencesKeys.CUSTOM_TEXT_COLOR] = customTextColor
            } else {
                preferences.remove(PreferencesKeys.CUSTOM_TEXT_COLOR)
            }
            val customBackgroundColor = settings.customBackgroundColorArgb
            if (customBackgroundColor != null) {
                preferences[PreferencesKeys.CUSTOM_BACKGROUND_COLOR] = customBackgroundColor
            } else {
                preferences.remove(PreferencesKeys.CUSTOM_BACKGROUND_COLOR)
            }
            writeGestureSettings(preferences, settings.gestureSettings)
            val customFontPath = settings.customFontPath
            if (customFontPath != null) {
                preferences[PreferencesKeys.CUSTOM_FONT_PATH] = customFontPath
            } else {
                preferences.remove(PreferencesKeys.CUSTOM_FONT_PATH)
            }
            val backgroundImagePath = settings.backgroundImagePath?.takeIf { it.isNotBlank() }
            if (backgroundImagePath != null) {
                preferences[PreferencesKeys.READER_BACKGROUND_PATH] = backgroundImagePath
            } else {
                preferences.remove(PreferencesKeys.READER_BACKGROUND_PATH)
            }
            preferences[PreferencesKeys.READER_BACKGROUND_SCRIM] =
                ReaderBackgroundImage.clampScrimAlpha(settings.backgroundScrimAlpha)
        }
    }

    private fun writeGestureSettings(preferences: MutablePreferences, settings: GestureSettings) {
        preferences[PreferencesKeys.GESTURE_LEFT_TAP] = settings.leftTapAction.name
        preferences[PreferencesKeys.GESTURE_MIDDLE_TAP] = settings.middleTapAction.name
        preferences[PreferencesKeys.GESTURE_RIGHT_TAP] = settings.rightTapAction.name
        preferences[PreferencesKeys.GESTURE_SWIPE_LEFT] = settings.swipeLeftAction.name
        preferences[PreferencesKeys.GESTURE_SWIPE_RIGHT] = settings.swipeRightAction.name
        preferences[PreferencesKeys.GESTURE_DOUBLE_TAP] = settings.doubleTapAction.name
        preferences[PreferencesKeys.GESTURE_LONG_PRESS] = settings.longPressAction.name
        preferences[PreferencesKeys.GESTURE_EDGE_ENABLED] = settings.edgeGestureEnabled
        preferences[PreferencesKeys.GESTURE_LEFT_EDGE_WIDTH] = settings.leftEdgeWidth
        preferences[PreferencesKeys.GESTURE_RIGHT_EDGE_WIDTH] = settings.rightEdgeWidth
    }

    override suspend fun updateReadingReminder(enabled: Boolean, hour: Int, minute: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.READING_REMINDER_ENABLED] = enabled
            preferences[PreferencesKeys.READING_REMINDER_HOUR] = hour
            preferences[PreferencesKeys.READING_REMINDER_MINUTE] = minute
        }
    }

    override fun getLibraryViewMode(): Flow<LibraryViewMode> = context.dataStore.data
        .retry(3) { it is IOException }
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences -> LibraryViewMode.fromStoredName(preferences[PreferencesKeys.LIBRARY_VIEW_MODE]) }

    override suspend fun setLibraryViewMode(mode: LibraryViewMode) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.LIBRARY_VIEW_MODE] = mode.name
        }
    }

    /**
     * Encoding and ordering both live in [SearchHistory]: the delimiter is escaped (a query holding
     * `|` used to split into two junk entries on the next read) and a repeated query is moved to the
     * front instead of being ignored.
     */
    override suspend fun addSearchHistory(query: String) {
        context.dataStore.edit { preferences ->
            val current = SearchHistory.decode(preferences[PreferencesKeys.SEARCH_HISTORY])
            preferences[PreferencesKeys.SEARCH_HISTORY] = SearchHistory.encode(
                SearchHistory.withQuery(current, query)
            )
        }
    }

    override fun getSearchHistory(): Flow<List<String>> = context.dataStore.data
        .retry(3) { it is IOException }
        .map { preferences -> SearchHistory.decode(preferences[PreferencesKeys.SEARCH_HISTORY]) }

    override suspend fun clearSearchHistory() {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SEARCH_HISTORY] = ""
        }
    }

    override suspend fun updateDailyReadingGoal(minutes: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DAILY_READING_GOAL_MINUTES] = minutes
        }
    }

    override fun getDailyReadingGoal(): Flow<Int> = context.dataStore.data
        .retry(3) { it is IOException }
        .map { preferences ->
            preferences[PreferencesKeys.DAILY_READING_GOAL_MINUTES] ?: 30
        }

    override suspend fun updateWeeklyReadingGoal(minutes: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.WEEKLY_READING_GOAL_MINUTES] = minutes
        }
    }

    override fun getWeeklyReadingGoal(): Flow<Int> = context.dataStore.data
        .retry(3) { it is IOException }
        .map { preferences ->
            preferences[PreferencesKeys.WEEKLY_READING_GOAL_MINUTES] ?: 210
        }

    override suspend fun updateMonthlyReadingGoal(minutes: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.MONTHLY_READING_GOAL_MINUTES] = minutes
        }
    }

    override fun getMonthlyReadingGoal(): Flow<Int> = context.dataStore.data
        .retry(3) { it is IOException }
        .map { preferences ->
            preferences[PreferencesKeys.MONTHLY_READING_GOAL_MINUTES] ?: 900
        }

    override suspend fun updateReadingWidgetSnapshot(bookTitle: String, progressPercent: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.WIDGET_BOOK_TITLE] = bookTitle
            preferences[PreferencesKeys.WIDGET_PROGRESS_PERCENT] = progressPercent.coerceIn(0, 100)
        }
    }

    override fun isOnboardingCompleted(): Flow<Boolean> = context.dataStore.data
        .retry(3) { it is IOException }
        .map { preferences ->
            preferences[PreferencesKeys.ONBOARDING_COMPLETED] ?: false
        }

    override suspend fun setOnboardingCompleted() {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.ONBOARDING_COMPLETED] = true
        }
    }

    override suspend fun updateCustomFontPath(path: String?) {
        context.dataStore.edit { preferences ->
            if (path != null) {
                preferences[PreferencesKeys.CUSTOM_FONT_PATH] = path
            } else {
                preferences.remove(PreferencesKeys.CUSTOM_FONT_PATH)
            }
        }
    }

    override fun getCustomFontPath(): Flow<String?> = context.dataStore.data
        .retry(3) { it is IOException }
        .map { preferences ->
            preferences[PreferencesKeys.CUSTOM_FONT_PATH]
        }
}
