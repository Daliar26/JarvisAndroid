package com.example.jarvis.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Озвучивание через системный TextToSpeech. Все колбэки передаются в главный поток. */
class Speaker(
    context: Context,
    private val onStatus: (String?) -> Unit,
    private val onSpeaking: (Boolean) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status -> onInit(status) }

    private fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            post { onStatus("Озвучивание недоступно на этом устройстве.") }
            return
        }
        val result = tts.setLanguage(Locale.forLanguageTag("ru-RU"))
        ready = result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
        post { onStatus(if (ready) null else "Русский голос не установлен в системе синтеза речи.") }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = post { onSpeaking(true) }
            override fun onDone(utteranceId: String?) = post { onSpeaking(false) }
            override fun onError(utteranceId: String?) = post { onSpeaking(false) }
        })
    }

    fun speak(text: String, rate: Float) {
        if (!ready) return
        tts.setSpeechRate(rate)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-${System.nanoTime()}")
    }

    fun stop() {
        if (ready) tts.stop()
        onSpeaking(false)
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }

    private fun post(block: () -> Unit) {
        main.post { block() }
    }
}
