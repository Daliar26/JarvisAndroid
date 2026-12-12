package com.example.jarvis.engine

import com.example.jarvis.data.NoteKind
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
    data class SavePreference(val text: String) : Command
    data object ListNotes : Command
    data object ListPreferences : Command
    data class Search(val query: String) : Command
    data object Repeat : Command
    data object PickFile : Command
    data class OpenSettings(val target: SettingsTarget) : Command
    data class OpenApp(val query: String) : Command
    data class ReminderAt(val hour: Int, val minute: Int, val text: String) : Command
    data class ReminderIn(val minutes: Int, val text: String) : Command
    data class Notify(val text: String) : Command
    data object ExportNotes : Command
    data object DeviceStatus : Command
    data object ShowModel : Command
    data object ShowTools : Command
    data class Unknown(val text: String) : Command
}

private const val MAX_TIMER_MINUTES = 1440
private const val MAX_SEARCH_RESULTS = 10

private val timerMinutes = Regex("(\\d+)\\s*мин")
private val timerHours = Regex("(\\d+)\\s*час")
private val clockTime = Regex("(\\d{1,2})[:.](\\d{2})")
private val inMinutes = Regex("через\\s+(\\d+)\\s*мин[а-я]*")
private val leadingIn = Regex("^\\s*в\\s+")

private val preferencePrefixes = listOf("запомни предпочтение", "предпочтение")
private val notePrefixes = listOf("запомни", "запиши заметку", "заметка", "запиши ")
private val searchPrefixes = listOf("найди", "поиск", "ищи")
private val notifyPrefixes = listOf("уведомление")
private val repeatPhrases = setOf("повтори", "повтори ответ", "еще раз", "повтори еще раз", "что ты сказал")
private val modelPhrases = setOf("модель", "модели", "покажи модель", "статус модели")
private val toolsPhrases = setOf("инструменты", "покажи инструменты", "список инструментов")
private val deviceWords = listOf("блютуз", "bluetooth", "wi-fi", "wifi", "вай-фай", "вайфай")

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormat = DateTimeFormatter.ofPattern("d MMMM yyyy, EEEE", Locale.forLanguageTag("ru"))

private const val HELP_TEXT =
    "Команды:\n" +
        "• привет, кто ты\n" +
        "• который час, какое сегодня число\n" +
        "• таймер на 5 минут (подтверждается в приложении часов)\n" +
        "• напомни в 18:30 купить хлеб, напомни через 10 минут чайник\n" +
        "• запомни: текст — заметка; запомни предпочтение: текст — предпочтение\n" +
        "• покажи заметки, мои предпочтения\n" +
        "• найди слово — поиск по заметкам, предпочтениям и истории\n" +
        "• повтори — повторить последний ответ\n" +
        "• уведомление: текст — показать уведомление\n" +
        "• экспортируй память — сохранить заметки в файл\n" +
        "• состояние — заряд, число записей, модель\n" +
        "• инструменты — список возможностей и их статус\n" +
        "• открой telegram — открыть установленное приложение\n" +
        "• открой настройки (звука, bluetooth, wi-fi)\n" +
        "• открой файл — показать начало текстового файла\n" +
        "Свободный диалог: импортируйте модель в «Меню → Модели»."

private const val UNKNOWN_TEXT =
    "Я пока не понимаю эту команду. Напишите «помощь», чтобы увидеть список команд. " +
        "Для свободного диалога импортируйте модель в «Меню → Модели»."

private fun normalize(s: String): String = s.lowercase().replace('ё', 'е')

private fun bodyAfter(original: String, prefix: String): String =
    original.substring(prefix.length).trimStart(' ', ':', ',', '-').trim()

/** Разбирает текст в команду. Чистая функция без Android-зависимостей. */
fun parse(raw: String): Command {
    val original = raw.trim()
    val text = normalize(original)
    if (text.isEmpty()) return Command.Unknown(original)

    preferencePrefixes.firstOrNull { original.startsWith(it, ignoreCase = true) }?.let { prefix ->
        val body = bodyAfter(original, prefix)
        return if (body.isEmpty()) Command.Unknown(original) else Command.SavePreference(body)
    }
    notifyPrefixes.firstOrNull { original.startsWith(it, ignoreCase = true) }?.let { prefix ->
        val body = bodyAfter(original, prefix)
        return if (body.isEmpty()) Command.Unknown(original) else Command.Notify(body)
    }
    notePrefixes.firstOrNull { original.startsWith(it, ignoreCase = true) }?.let { prefix ->
        val body = bodyAfter(original, prefix)
        return if (body.isEmpty()) Command.Unknown(original) else Command.SaveNote(body)
    }
    searchPrefixes.firstOrNull { original.startsWith(it, ignoreCase = true) }?.let { prefix ->
        val body = bodyAfter(original, prefix)
        return if (body.isEmpty()) Command.Unknown(original) else Command.Search(body)
    }
    if (original.startsWith("напомни", ignoreCase = true)) {
        return parseReminder(original.substring("напомни".length), original)
    }

    return when {
        text.contains("покажи заметки") || text.contains("мои заметки") || text.contains("список заметок") ->
            Command.ListNotes

        text.contains("мои предпочтения") || text.contains("покажи предпочтения") ||
            text.contains("список предпочтений") -> Command.ListPreferences

        text in repeatPhrases -> Command.Repeat

        text.startsWith("экспорт") || text.startsWith("сохрани заметки") -> Command.ExportNotes

        text == "состояние" || text == "статус" || text.startsWith("состояние ") -> Command.DeviceStatus

        text in modelPhrases -> Command.ShowModel

        text in toolsPhrases -> Command.ShowTools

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

        text.contains("настройк") || (text.contains("открой") && deviceWords.any { text.contains(it) }) ->
            Command.OpenSettings(settingsTarget(text))

        original.startsWith("открой ", ignoreCase = true) && original.substring(7).isNotBlank() ->
            Command.OpenApp(original.substring(7).trim())

        text.contains("который час") || text.contains("сколько времени") || text.contains("время") ->
            Command.Time

        text.contains("какая дата") || text.contains("какое число") || text.contains("какой сегодня день") ||
            text.contains("какое сегодня число") -> Command.Date

        else -> Command.Unknown(original)
    }
}

private fun settingsTarget(text: String): SettingsTarget = when {
    text.contains("блютуз") || text.contains("bluetooth") -> SettingsTarget.BLUETOOTH
    text.contains("wi-fi") || text.contains("wifi") || text.contains("вай-фай") || text.contains("вайфай") ->
        SettingsTarget.WIFI
    text.contains("звук") -> SettingsTarget.SOUND
    else -> SettingsTarget.GENERAL
}

/** rest — текст после слова «напомни». Время выделяется из текста, остальное становится описанием. */
private fun parseReminder(rest: String, original: String): Command {
    val lower = normalize(rest)
    val relative = inMinutes.find(lower)
    if (relative != null) {
        val minutes = relative.groupValues[1].toIntOrNull() ?: return Command.Unknown(original)
        val body = cleanReminderText(rest.removeRange(relative.range))
        return if (body.isEmpty()) Command.Unknown(original) else Command.ReminderIn(minutes, body)
    }
    val absolute = clockTime.find(lower) ?: return Command.Unknown(original)
    val hour = absolute.groupValues[1].toIntOrNull() ?: return Command.Unknown(original)
    val minute = absolute.groupValues[2].toIntOrNull() ?: return Command.Unknown(original)
    val body = cleanReminderText(rest.removeRange(absolute.range))
    return if (body.isEmpty()) Command.Unknown(original) else Command.ReminderAt(hour, minute, body)
}

private fun cleanReminderText(s: String): String =
    s.replace(leadingIn, "").trim(' ', ',', ':', '-')

/** Ищет приложение: точное совпадение названия, затем начало, затем вхождение. */
fun findApp(query: String, apps: List<AppEntry>): AppEntry? {
    val q = normalize(query.trim())
    if (q.isEmpty()) return null
    val labeled = apps.map { normalize(it.label) to it }
    return labeled.firstOrNull { it.first == q }?.second
        ?: labeled.firstOrNull { it.first.startsWith(q) }?.second
        ?: labeled.firstOrNull { it.first.contains(q) }?.second
}

private fun search(query: String, context: EngineContext): Reply {
    val q = normalize(query)
    val hits = buildList<String> {
        context.notes.filter { normalize(it).contains(q) }.forEach { add("Заметка: $it") }
        context.preferences.filter { normalize(it).contains(q) }.forEach { add("Предпочтение: $it") }
        context.history
            .filter { normalize(it.text).contains(q) }
            .forEach { add((if (it.fromUser) "Вы: " else "Jarvis: ") + it.text) }
    }.take(MAX_SEARCH_RESULTS)
    return Reply(
        if (hits.isEmpty()) "Ничего не найдено по запросу «$query»."
        else "Найдено:\n" + hits.joinToString("\n")
    )
}

private fun numbered(title: String, items: List<String>, empty: String): Reply = Reply(
    if (items.isEmpty()) empty
    else "$title\n" + items.mapIndexed { i, item -> "${i + 1}. $item" }.joinToString("\n")
)

/** Формирует ответ на команду. Не обращается к сети и файлам. */
fun answer(command: Command, context: EngineContext): Reply = when (command) {
    Command.Greeting -> Reply("Здравствуйте. Я Jarvis. Чем могу помочь?")
    Command.Identity -> Reply(
        "Я Jarvis, помощник для Android. Для свободного диалога импортируйте модель в «Меню → Модели». " +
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

    is Command.SaveNote -> Reply("Заметка сохранена.", noteToSave = NewNote(command.text, NoteKind.NOTE))
    is Command.SavePreference -> Reply(
        "Предпочтение сохранено.",
        noteToSave = NewNote(command.text, NoteKind.PREFERENCE),
    )
    Command.ListNotes -> numbered("Заметки:", context.notes, "Заметок пока нет.")
    Command.ListPreferences -> numbered("Предпочтения:", context.preferences, "Предпочтений пока нет.")
    is Command.Search -> search(command.query, context)
    Command.Repeat -> context.history.lastOrNull { !it.fromUser }?.let { Reply(it.text) }
        ?: Reply("Пока нечего повторять.")

    Command.PickFile -> Reply("Выберите текстовый файл, я покажу его начало.", Effect.PickFile)
    is Command.OpenSettings -> Reply("Открываю настройки.", Effect.OpenSettings(command.target))

    is Command.OpenApp -> {
        val app = findApp(command.query, context.apps)
        if (app == null) {
            Reply("Приложение «${command.query}» не найдено среди установленных.")
        } else {
            Reply("Открываю ${app.label}.", Effect.OpenApp(app.packageName, app.label))
        }
    }

    is Command.ReminderAt ->
        if (command.hour in 0..23 && command.minute in 0..59) {
            val time = "%02d:%02d".format(command.hour, command.minute)
            Reply(
                "Ставлю напоминание на $time: ${command.text}. Подтвердите его в приложении часов.",
                Effect.SetAlarm(command.hour, command.minute, command.text),
            )
        } else {
            Reply("Проверьте время: часы от 0 до 23, минуты от 0 до 59.")
        }

    is Command.ReminderIn ->
        if (command.minutes in 1..MAX_TIMER_MINUTES) {
            val target = context.now.plusMinutes(command.minutes.toLong())
            val time = "%02d:%02d".format(target.hour, target.minute)
            Reply(
                "Ставлю напоминание на $time (через ${command.minutes} мин): ${command.text}. " +
                    "Подтвердите его в приложении часов.",
                Effect.SetAlarm(target.hour, target.minute, command.text),
            )
        } else {
            Reply("Укажите время напоминания от 1 до $MAX_TIMER_MINUTES минут.")
        }

    Command.ExportNotes ->
        if (context.notes.isEmpty() && context.preferences.isEmpty()) {
            Reply("Памяти пока нет, экспортировать нечего.")
        } else {
            Reply("Выберите, куда сохранить файл с памятью.", Effect.ExportNotes)
        }
    is Command.Notify -> Reply("Показываю уведомление.", Effect.Notify(command.text))
    Command.DeviceStatus -> Reply(statusText(context.status))
    Command.ShowModel -> Reply(
        "Модель: ${context.status.modelState}. Импорт и проверка GGUF-файла — в окне «Модели». " +
            "Ответы на свободный текст дают импортированная модель, а команды — встроенный разбор."
    )
    Command.ShowTools -> Reply("Инструменты и их статус:\n" + renderTools())
    is Command.Unknown -> Reply(UNKNOWN_TEXT)
}

private fun statusText(status: DeviceStatus): String = listOf(
    "Заряд: " + (status.batteryPercent?.let { "$it%" } ?: "неизвестно"),
    "Заметок: ${status.notesCount}",
    "Предпочтений: ${status.preferencesCount}",
    "Модель: ${status.modelState}",
).joinToString("\n")

/** Встроенный движок команд. Честно не является языковой моделью. */
class RuleEngine : AiEngine {
    override val name: String = "Встроенные команды"

    override suspend fun respond(input: String, context: EngineContext): Reply =
        answer(parse(input), context)
}
