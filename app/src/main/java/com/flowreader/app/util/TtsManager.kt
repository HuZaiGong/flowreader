package com.flowreader.app.util

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class TtsState(
    val isReady: Boolean = false,
    val isSpeaking: Boolean = false,
    val error: String? = null
)

@Singleton
class TtsManager @Inject constructor(
    @ApplicationContext context: Context
) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()
    private var pendingText: String? = null

    private fun ensureEngine() {
        if (tts != null) return
        try {
            tts = TextToSpeech(appContext, this).also { engine ->
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _state.value = _state.value.copy(isSpeaking = true, error = null)
            }

            override fun onDone(utteranceId: String?) {
                _state.value = _state.value.copy(isSpeaking = false)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _state.value = _state.value.copy(isSpeaking = false, error = "朗读失败")
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _state.value = _state.value.copy(isSpeaking = false, error = "朗读失败: $errorCode")
            }
                })
            }
        } catch (e: Exception) {
            _state.value = TtsState(error = "TTS 初始化失败: ${e.localizedMessage ?: "未知错误"}")
        }
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            tts?.shutdown()
            tts = null
            _state.value = TtsState(error = "TTS 初始化失败")
            return
        }
        val engine = tts ?: return
        // System locales without an installed voice pack (common on Chinese devices for regional
        // locales, and on emulators) made the old code mark TTS permanently "not ready": speak()
        // then queued text into pendingText forever and the reader's TTS button did nothing.
        // Try the system locale first, then fall back to the language packs Android usually has.
        val candidates = listOf(
            Locale.getDefault(),
            Locale.SIMPLIFIED_CHINESE,
            Locale.TRADITIONAL_CHINESE,
            Locale.CHINESE,
            Locale.US,
            Locale.UK,
            Locale.ENGLISH,
            Locale.ROOT
        )
        var languageSupported = false
        for (locale in candidates) {
            val result = engine.setLanguage(locale)
            if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                languageSupported = true
                break
            }
        }
        // Keep the initialized engine usable even when no listed pack is reported: the platform
        // may still speak with its own default voice, and a real failure arrives via onError.
        _state.value = TtsState(
            isReady = true,
            error = if (languageSupported) null else "当前系统语言不支持朗读"
        )
        pendingText?.let { text ->
            pendingText = null
            speak(text)
        }
    }

    fun speak(text: String) {
        val content = text.replace(Regex("\\s+"), " ").trim().take(3800)
        if (content.isBlank()) return
        ensureEngine()
        if (!_state.value.isReady) {
            pendingText = content
            return
        }
        tts?.speak(content, TextToSpeech.QUEUE_FLUSH, null, "reader-content")
    }

    fun pause() {
        tts?.stop()
        pendingText = null
        _state.value = _state.value.copy(isSpeaking = false)
    }

    fun stop() {
        tts?.stop()
        pendingText = null
        _state.value = _state.value.copy(isSpeaking = false)
    }

    fun shutdown() {
        tts?.shutdown()
        tts = null
        pendingText = null
        _state.value = TtsState()
    }
}
