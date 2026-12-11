package com.example.jarvis.llm

import com.example.jarvis.engine.HistoryItem

/**
 * Сборка промпта в формате ChatML (Qwen, Phi и другие модели с этим шаблоном).
 * История обрезается по бюджету символов: остаются самые свежие сообщения.
 */
object ChatPrompt {
    /** Строки, на которых останавливается ответ. Передаются в generate как стоп-строки. */
    val STOP_STRINGS: Array<String> = arrayOf("<|im_end|>", "<|endoftext|>", "</s>", "<|eot_id|>")

    private const val MESSAGE_OVERHEAD = 32

    fun build(system: String, history: List<HistoryItem>, userText: String, maxChars: Int): String {
        val systemBlock = "<|im_start|>system\n$system<|im_end|>\n"
        val userBlock = "<|im_start|>user\n$userText<|im_end|>\n<|im_start|>assistant\n"
        var budget = maxChars - systemBlock.length - userBlock.length

        val kept = ArrayList<HistoryItem>()
        for (item in history.asReversed()) {
            val cost = item.text.length + MESSAGE_OVERHEAD
            if (cost > budget) break
            kept.add(item)
            budget -= cost
        }

        return buildString {
            append(systemBlock)
            for (item in kept.asReversed()) {
                val role = if (item.fromUser) "user" else "assistant"
                append("<|im_start|>$role\n${item.text}<|im_end|>\n")
            }
            append(userBlock)
        }
    }
}
