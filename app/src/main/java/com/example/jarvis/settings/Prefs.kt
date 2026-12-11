package com.example.jarvis.settings

import android.content.Context

class Prefs(context: Context) {
    private val prefs = context.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)

    var speakReplies: Boolean
        get() = prefs.getBoolean(KEY_SPEAK, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SPEAK, value).apply()
        }

    var speechRate: Float
        get() = prefs.getFloat(KEY_RATE, 1f)
        set(value) {
            prefs.edit().putFloat(KEY_RATE, value.coerceIn(0.5f, 1.5f)).apply()
        }

    /** Имя импортированного GGUF-файла в каталоге models приложения. */
    var modelFileName: String?
        get() = prefs.getString(KEY_MODEL, null)
        set(value) {
            prefs.edit().putString(KEY_MODEL, value).apply()
        }

    private companion object {
        const val KEY_SPEAK = "speak_replies"
        const val KEY_RATE = "speech_rate"
        const val KEY_MODEL = "model_file"
    }
}
