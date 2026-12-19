package com.flowreader.app.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsRepositoryFlowTest {

    @Test
    fun widgetAndHistoryWritesDoNotReemitAppSettings() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = SettingsRepositoryImpl(context)
        var emissions = 0
        val collector = launch(Dispatchers.Unconfined) {
            repository.appSettings.collect { emissions++ }
        }
        withTimeout(5_000L) {
            while (emissions == 0) delay(10L)
        }
        val afterInitial = emissions

        repository.updateReadingWidgetSnapshot("测试书名", 42)
        repository.addSearchHistory("心流")
        delay(300L)

        assertEquals(afterInitial, emissions)
        collector.cancel()
    }
}
