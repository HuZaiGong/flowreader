package com.flowreader.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowreader.app.domain.model.AppSettings
import com.flowreader.app.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Supplies the app shell (theme mode + color source) to [FlowReaderNavHost].
 *
 * Before v52 `Navigation.kt` reached into the settings DataStore directly and parsed the raw
 * `theme` key itself, which made that key load-bearing in two unrelated places.
 */
@HiltViewModel
class AppShellViewModel @Inject constructor(
    settingsRepository: SettingsRepository
) : ViewModel() {

    val appSettings: StateFlow<AppSettings> = settingsRepository.appSettings
        // The shell only consumes theme/color fields and the locale tag. Reader-settings or
        // reminder writes must not recompose the whole navigation root and every screen subtree.
        .distinctUntilChanged { old, new ->
            old.themeMode == new.themeMode &&
                old.colorSource == new.colorSource &&
                old.colorPreset == new.colorPreset &&
                old.customSeedArgb == new.customSeedArgb &&
                old.language == new.language
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
}
