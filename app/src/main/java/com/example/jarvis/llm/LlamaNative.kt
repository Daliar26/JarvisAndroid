package com.example.jarvis.llm

/** Обратный вызов из нативного кода: получает очередной кусок текста, возвращает false, чтобы остановить генерацию. */
fun interface TokenCallback {
    fun onToken(text: String): Boolean
}

/**
 * Нативные функции llama.cpp (cpp/jarvis_llm.cpp). Имена JNI-функций и порядок параметров должны совпадать с C++.
 * Библиотека загружается при первом обращении, поэтому ошибка загрузки проявляется только при использовании модели.
 */
object LlamaNative {
    /** Причины остановки, см. kReason* в jarvis_llm.cpp. */
    const val REASON_END = 0
    const val REASON_MAX_TOKENS = 1
    const val REASON_CANCELLED = 2

    init {
        System.loadLibrary("jarvis_llm")
    }

    /** Возвращает ненулевой дескриптор сессии. Ошибки выбрасываются как IllegalStateException. */
    external fun load(path: String, nCtx: Int, nThreads: Int): Long

    /**
     * Генерирует ответ на готовый промпт (ChatML собирается в Kotlin). Возвращает причину остановки.
     * temperature <= 0 включает жадный выбор токена.
     */
    external fun generate(
        handle: Long,
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        seed: Int,
        stops: Array<String>,
        callback: TokenCallback,
    ): Int

    /** Просит остановить текущую генерацию; безопасно вызывать во время generate. */
    external fun cancel(handle: Long)

    /** Освобождает модель и контекст. Нельзя вызывать с уже освобождённым дескриптором. */
    external fun free(handle: Long)
}
