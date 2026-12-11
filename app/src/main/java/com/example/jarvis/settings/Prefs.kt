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

    /** Температура генерации: 0 — жадный выбор, выше — разнообразнее. */
    var temperature: Float
        get() = prefs.getFloat(KEY_TEMP, 0.7f)
        set(value) {
            prefs.edit().putFloat(KEY_TEMP, value.coerceIn(0f, 1.5f)).apply()
        }

    /** Максимум новых токенов в ответе. */
    var maxTokens: Int
        get() = prefs.getInt(KEY_MAX_TOKENS, 256)
        set(value) {
            prefs.edit().putInt(KEY_MAX_TOKENS, value.coerceIn(32, 1024)).apply()
        }

    /** Размер контекста в токенах: история и ответ должны в него помещаться. */
    var contextSize: Int
        get() = prefs.getInt(KEY_CONTEXT, 2048)
        set(value) {
            prefs.edit().putInt(KEY_CONTEXT, value.coerceIn(512, 4096)).apply()
        }

    /** Число потоков для вычислений. */
    var threads: Int
        get() = prefs.getInt(KEY_THREADS, 4)
        set(value) {
            prefs.edit().putInt(KEY_THREADS, value.coerceIn(1, 8)).apply()
        }

    private companion object {
        const val KEY_SPEAK = "speak_replies"
        const val KEY_RATE = "speech_rate"
        const val KEY_MODEL = "model_file"
        const val KEY_TEMP = "temperature"
        const val KEY_MAX_TOKENS = "max_tokens"
        const val KEY_CONTEXT = "context_size"
        const val KEY_THREADS = "threads"
    }
}
