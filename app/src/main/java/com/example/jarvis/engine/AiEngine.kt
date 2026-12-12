package com.example.jarvis.engine

import com.example.jarvis.data.NoteKind
import java.time.LocalDateTime

/** Действие, которое движок просит выполнить Android-слой. Сам движок ничего не исполняет. */
sealed interface Effect {
    data class OpenSettings(val target: SettingsTarget) : Effect
    data class SetTimer(val minutes: Int, val label: String) : Effect
    data class SetAlarm(val hour: Int, val minute: Int, val label: String) : Effect
    data class OpenApp(val packageName: String, val label: String) : Effect
    data class Notify(val text: String) : Effect
    data object ExportNotes : Effect
    data class InstallApk(val path: String) : Effect
    data object PickFile : Effect
}

enum class SettingsTarget { GENERAL, SOUND, BLUETOOTH, WIFI }

data class NewNote(val text: String, val kind: NoteKind = NoteKind.NOTE)

data class Reply(
    val text: String,
    val effect: Effect? = null,
    val noteToSave: NewNote? = null,
)

/** Установленное приложение с лаунчер-иконкой. */
data class AppEntry(val label: String, val packageName: String)

/** Сообщение истории: fromUser = true для пользователя, false для ассистента. */
data class HistoryItem(val fromUser: Boolean, val text: String)

/** Сведения о состоянии устройства и модели для команды «состояние». */
data class DeviceStatus(
    val batteryPercent: Int?,
    val notesCount: Int,
    val preferencesCount: Int,
    val modelState: String,
)

/** Всё, что движок может использовать для ответа. Собирается в ViewModel до добавления текущего запроса. */
data class EngineContext(
    val now: LocalDateTime,
    val notes: List<String>,
    val preferences: List<String>,
    val history: List<HistoryItem>,
    val apps: List<AppEntry>,
    val status: DeviceStatus = DeviceStatus(null, 0, 0, "не импортирована"),
)

/** Точка подключения движка. Локальную LLM можно добавить как ещё одну реализацию. */
interface AiEngine {
    val name: String
    suspend fun respond(input: String, context: EngineContext): Reply
}
