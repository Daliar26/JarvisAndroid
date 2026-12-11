package com.example.jarvis.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class GenParams(
    val maxTokens: Int,
    val temperature: Float,
    val topP: Float,
    val seed: Int,
)

/**
 * Жизненный цикл модели: загрузка по требованию, потоковая генерация, отмена, освобождение.
 * Одновременно допускается одна генерация: это обеспечивает ViewModel через флаг busy.
 */
class LocalModel {
    private val lock = Any()

    @Volatile
    private var handle: Long = 0L

    val isLoaded: Boolean
        get() = handle != 0L

    /** Загружает GGUF-файл в память. Если модель уже была загружена, сначала освобождает её. */
    suspend fun load(file: File, nCtx: Int, threads: Int) {
        withContext(Dispatchers.IO) {
            close()
            val h = LlamaNative.load(file.absolutePath, nCtx, threads)
            synchronized(lock) { handle = h }
        }
    }

    /** Генерирует ответ, куски текста передаются в onText по мере появления. Возвращает причину остановки. */
    suspend fun generate(prompt: String, params: GenParams, onText: (String) -> Unit): Int =
        withContext(Dispatchers.Default) {
            val h = handle
            check(h != 0L) { "модель не загружена" }
            LlamaNative.generate(
                h,
                prompt,
                params.maxTokens,
                params.temperature,
                params.topP,
                params.seed,
                ChatPrompt.STOP_STRINGS,
                TokenCallback { text ->
                    onText(text)
                    true
                },
            )
        }

    /** Просит остановить генерацию. Безопасно вызывать во время generate. */
    fun cancel() = synchronized(lock) {
        if (handle != 0L) LlamaNative.cancel(handle)
    }

    /** Освобождает модель. Не вызывать во время generate: ViewModel проверяет это сама. */
    fun close() = synchronized(lock) {
        if (handle != 0L) {
            LlamaNative.free(handle)
            handle = 0L
        }
    }
}
