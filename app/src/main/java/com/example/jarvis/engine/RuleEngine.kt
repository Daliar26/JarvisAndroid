package com.example.jarvis.engine

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

sealed interface Command {
    data object Greeting : Command
    data object Identity : Command
    data object Help : Command
    data object Time : Command
    data object Date : Command
    data class Timer(val minutes: Int) : Command
    data class SaveNote(val text: String) : Command
    data object ListNotes : Command
    data object PickFile : Command
    data class OpenSettings(val target: SettingsTarget) : Command
    data class Unknown(val text: String) : Command
}

private const val MAX_TIMER_MINUTES = 1440

private val timerMinutes = Regex("(\\d+)\\s*мин")
private val timerHours = Regex("(\\d+)\\s*час")
private val notePrefixes = listOf("запомни", "запиши заметку", "заметка", "запиши ")
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormat = DateTimeFormatter.ofPattern("d MMMM yyyy, EEEE", Locale.forLanguageTag("ru"))

private const val HELP_TEXT =
    "Команды:\n" +
        "• привет, кто ты\n" +
        "• который час, какое сегодня число\n" +
        "• таймер на 5 минут (подтверждается в приложении часов)\n" +
        "• запомни: текст — сохранить заметку\n" +
        "• покажи заметки\n" +
        "• открой настройки (звука, bluetooth, wi-fi)\n" +
        "• открой файл — показать начало текстового файла\n" +
        "Свободный диалог пока недоступен: языковая модель не подключена."

private const val UNKNOWN_TEXT =
    "Я пока не понимаю эту команду. Напишите «помощь», чтобы увидеть список команд. " +
        "Языковая модель не подключена, поэтому свободный диалог недоступен."

/** Разбирает текст в команду. Чистая функция без Android-зависимостей. */
fun parse(raw: String): Command {
    val original = raw.trim()
    val text = original.lowercase().replace('ё', 'е')
    if (text.isEmpty()) return Command.Unknown(original)

    val prefix = notePrefixes.firstOrNull { original.startsWith(it, ignoreCase = true) }
    if (prefix != null) {
        val body = original.substring(prefix.length).trimStart(' ', ':', ',', '-').trim()
        return if (body.isEmpty()) Command.Unknown(original) else Command.SaveNote(body)
    }

    return when {
        text.contains("покажи заметки") || text.contains("мои заметки") || text.contains("список заметок") ->
            Command.ListNotes

        "таймер" in text -> {
            val minutes = timerHours.find(text)?.groupValues?.get(1)?.toIntOrNull()?.times(60)
                ?: timerMinutes.find(text)?.groupValues?.get(1)?.toIntOrNull()
            if (minutes != null) Command.Timer(minutes) else Command.Unknown(original)
        }

        text.startsWith("привет") || text.startsWith("здравству") || text.startsWith("добрый") ||
            text.startsWith("доброе") || text.startsWith("hello") -> Command.Greeting

        text.contains("кто ты") || text.contains("ты кто") || text.contains("как тебя зовут") -> Command.Identity

        text.contains("помощь") || text.contains("помоги") || text.contains("что ты умеешь") ||
            text.contains("команды") || text.contains("help") -> Command.Help

        (text.contains("открой") || text.contains("выбери") || text.contains("прочитай")) &&
            text.contains("файл") -> Command.PickFile

        text.contains("открой") || text.contains("настройк") -> when {
            text.contains("блютуз") || text.contains("bluetooth") -> Command.OpenSettings(SettingsTarget.BLUETOOTH)
            text.contains("wi-fi") || text.contains("wifi") || text.contains("вай-фай") ||
                text.contains("вайфай") -> Command.OpenSettings(SettingsTarget.WIFI)
            text.contains("звук") -> Command.OpenSettings(SettingsTarget.SOUND)
            text.contains("настройк") -> Command.OpenSettings(SettingsTarget.GENERAL)
            else -> Command.Unknown(original)
        }

        text.contains("который час") || text.contains("сколько времени") || text.contains("время") ->
            Command.Time

        text.contains("какая дата") || text.contains("какое число") || text.contains("какой сегодня день") ||
            text.contains("какое сегодня число") -> Command.Date

        else -> Command.Unknown(original)
    }
}

/** Формирует ответ на команду. Не обращается к сети и файлам. */
fun answer(command: Command, context: EngineContext): Reply = when (command) {
    Command.Greeting -> Reply("Здравствуйте. Я Jarvis. Чем могу помочь?")
    Command.Identity -> Reply(
        "Я Jarvis, помощник для Android. Языковая модель пока не подключена, " +
            "поэтому отвечаю по встроенным командам."
    )
    Command.Help -> Reply(HELP_TEXT)
    Command.Time -> Reply("Сейчас ${context.now.format(timeFormat)}.")
    Command.Date -> Reply("Сегодня ${context.now.format(dateFormat)}.")
    is Command.Timer ->
        if (command.minutes in 1..MAX_TIMER_MINUTES) {
            Reply(
                "Ставлю таймер на ${command.minutes} мин. Подтвердите его в приложении часов.",
                Effect.SetTimer(command.minutes, "Jarvis"),
            )
        } else {
            Reply("Укажите время таймера от 1 до $MAX_TIMER_MINUTES минут.")
        }
    is Command.SaveNote -> Reply("Заметка сохранена.", noteToSave = command.text)
    Command.ListNotes -> Reply(
        if (context.notes.isEmpty()) {
            "Заметок пока нет."
        } else {
            "Заметки:\n" + context.notes.mapIndexed { i, note -> "${i + 1}. $note" }.joinToString("\n")
        }
    )
    Command.PickFile -> Reply("Выберите текстовый файл, я покажу его начало.", Effect.PickFile)
    is Command.OpenSettings -> Reply("Открываю настройки.", Effect.OpenSettings(command.target))
    is Command.Unknown -> Reply(UNKNOWN_TEXT)
}

/** Встроенный движок команд. Честно не является языковой моделью. */
class RuleEngine : AiEngine {
    override val name: String = "Встроенные команды (LLM не подключена)"

    override suspend fun respond(input: String, context: EngineContext): Reply =
        answer(parse(input), context)
}
