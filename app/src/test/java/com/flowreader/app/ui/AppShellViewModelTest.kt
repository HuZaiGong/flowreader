package com.flowreader.app.ui

import com.flowreader.app.domain.model.AppSettings
import com.flowreader.app.domain.model.AppThemeMode
import com.flowreader.app.domain.repository.SettingsRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * The shell's settings flow must not fan out reader-setting or reminder writes into a root
 * recomposition. Only the fields read by `FlowReaderNavHost` should produce emissions.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AppShellViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val settingsRepository = mockk<SettingsRepository>(relaxed = true)
    private val settings = MutableStateFlow(AppSettings())

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { settingsRepository.appSettings } returns settings
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun readerSettingChangesDoNotEmitButThemeChangesDo() = runTest(dispatcher) {
        val viewModel = AppShellViewModel(settingsRepository)
        val collected = mutableListOf<AppSettings>()
        val collector = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.appSettings.collect { collected.add(it) }
        }
        advanceUntilIdle()
        val initialCount = collected.size

        settings.value = settings.value.copy(
            defaultReadingSettings = settings.value.defaultReadingSettings.copy(fontSize = 24)
        )
        advanceUntilIdle()
        assertEquals(initialCount, collected.size)

        settings.value = settings.value.copy(themeMode = AppThemeMode.DARK)
        advanceUntilIdle()
        assertEquals(initialCount + 1, collected.size)
        assertEquals(AppThemeMode.DARK, collected.last().themeMode)

        collector.cancel()
    }
}
