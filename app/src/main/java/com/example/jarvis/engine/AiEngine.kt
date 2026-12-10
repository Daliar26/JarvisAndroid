package com.example.jarvis.engine

import java.time.LocalDateTime

/** Действие, которое движок просит выполнить Android-слой. Сам движок ничего не исполняет. */
sealed interface Effect {
    data class OpenSettings(val target: SettingsTarget) : Effect
    data class SetTimer(val minutes: Int, val label: String) : Effect
    data object PickFile : Effect
}

enum class SettingsTarget { GENERAL, SOUND, BLUETOOTH, WIFI }

data class Reply(
    val text: String,
    val effect: Effect? = null,
    val noteToSave: String? = null,
)

data class EngineContext(
    val now: LocalDateTime,
    val notes: List<String>,
)

/** Точка подключения движка. Локальную LLM можно добавить как ещё одну реализацию. */
interface AiEngine {
    val name: String
    suspend fun respond(input: String, context: EngineContext): Reply
}
