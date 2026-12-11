package com.example.jarvis.llm

import com.example.jarvis.engine.HistoryItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChatPromptTest {
    @Test
    fun promptHasSystemHistoryAndOpenAssistantTurn() {
        val prompt = ChatPrompt.build(
            "Ты Jarvis.",
            listOf(HistoryItem(true, "привет"), HistoryItem(false, "здравствуйте")),
            "как дела",
            maxChars = 4000,
        )
        assertTrue(prompt.startsWith("<|im_start|>system\nТы Jarvis.<|im_end|>\n"))
        assertTrue(prompt.contains("<|im_start|>user\nпривет<|im_end|>\n"))
        assertTrue(prompt.contains("<|im_start|>assistant\nздравствуйте<|im_end|>\n"))
        assertTrue(prompt.endsWith("<|im_start|>user\nкак дела<|im_end|>\n<|im_start|>assistant\n"))
    }

    @Test
    fun oldestHistoryIsDroppedFirstWhenBudgetIsTight() {
        val history = (1..10).map { HistoryItem(it % 2 == 1, "сообщение $it " + "x".repeat(100)) }
        val prompt = ChatPrompt.build("sys", history, "вопрос", maxChars = 700)
        assertFalse(prompt.contains("сообщение 1 "))
        assertTrue(prompt.contains("сообщение 10 "))
    }

    @Test
    fun emptyHistoryKeepsOnlyCurrentQuestion() {
        val prompt = ChatPrompt.build("sys", emptyList(), "вопрос", maxChars = 1000)
        assertEquals(1, Regex("<\\|im_start\\|>user").findAll(prompt).count())
    }

    @Test
    fun stopStringsIncludeChatmlEndMarker() {
        assertTrue(ChatPrompt.STOP_STRINGS.contains("<|im_end|>"))
    }
}
