package com.example.jarvis.engine

import com.example.jarvis.data.NoteKind
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RuleEngineTest {
    private val telegram = AppEntry("Telegram", "org.telegram.messenger")
    private val calendar = AppEntry("Календарь", "com.example.calendar")

    private fun ctx(
        notes: List<String> = emptyList(),
        prefs: List<String> = emptyList(),
        history: List<HistoryItem> = emptyList(),
        apps: List<AppEntry> = emptyList(),
    ) = EngineContext(LocalDateTime.of(2026, 12, 11, 9, 5), notes, prefs, history, apps)

    // ---- базовые команды ----

    @Test
    fun greetingIsRecognizedRegardlessOfCyrillicCase() {
        assertEquals(Command.Greeting, parse("Привет"))
        assertEquals(Command.Greeting, parse("ПРИВЕТ, Jarvis"))
    }

    @Test
    fun timerParsesMinutesAndHours() {
        assertEquals(Command.Timer(5), parse("поставь таймер на 5 минут"))
        assertEquals(Command.Timer(15), parse("Таймер 15 мин"))
        assertEquals(Command.Timer(60), parse("таймер на 1 час"))
    }

    @Test
    fun timerOutOfRangeIsRejectedWithoutEffect() {
        assertNull(answer(Command.Timer(0), ctx()).effect)
        assertNull(answer(Command.Timer(1441), ctx()).effect)
    }

    @Test
    fun emptyInputIsUnknown() {
        assertIs<Command.Unknown>(parse("   "))
    }

    @Test
    fun timeAndDateUseInjectedClock() {
        assertEquals("Сейчас 09:05.", answer(Command.Time, ctx()).text)
        assertEquals("Сегодня 11 декабря 2026, пятница.", answer(Command.Date, ctx()).text)
    }

    @Test
    fun unknownInputIsHonestAboutMissingModel() {
        val reply = answer(parse("расскажи анекдот"), ctx())
        assertTrue(reply.text.contains("помощь"))
        assertTrue(reply.text.contains("Языковая модель не подключена"))
        assertNull(reply.effect)
    }

    // ---- настройки и файлы ----

    @Test
    fun settingsTargetsAreDetected() {
        assertEquals(Command.OpenSettings(SettingsTarget.BLUETOOTH), parse("открой настройки bluetooth"))
        assertEquals(Command.OpenSettings(SettingsTarget.SOUND), parse("открой настройки звука"))
        assertEquals(Command.OpenSettings(SettingsTarget.WIFI), parse("настройки wi-fi"))
        assertEquals(Command.OpenSettings(SettingsTarget.GENERAL), parse("открой настройки"))
        assertEquals(Command.OpenSettings(SettingsTarget.BLUETOOTH), parse("открой блютуз"))
    }

    @Test
    fun fileCommandOpensPickerEffect() {
        assertEquals(Command.PickFile, parse("открой файл"))
        assertEquals(Effect.PickFile, answer(Command.PickFile, ctx()).effect)
    }

    // ---- память: заметки и предпочтения ----

    @Test
    fun noteSavesAsNoteKind() {
        assertEquals(Command.SaveNote("Купить молоко"), parse("Запомни: Купить молоко"))
        assertEquals(NewNote("Купить молоко", NoteKind.NOTE), answer(Command.SaveNote("Купить молоко"), ctx()).noteToSave)
    }

    @Test
    fun preferenceSavesAsPreferenceKind() {
        assertEquals(Command.SavePreference("отвечай короче"), parse("запомни предпочтение: отвечай короче"))
        assertEquals(
            NewNote("отвечай короче", NoteKind.PREFERENCE),
            answer(Command.SavePreference("отвечай короче"), ctx()).noteToSave,
        )
    }

    @Test
    fun emptyNoteOrPreferenceIsUnknown() {
        assertIs<Command.Unknown>(parse("запомни"))
        assertIs<Command.Unknown>(parse("запомни предпочтение"))
    }

    @Test
    fun notesListingShowsEmptyAndNumberedStates() {
        assertEquals("Заметок пока нет.", answer(Command.ListNotes, ctx()).text)
        assertEquals("Заметки:\n1. а\n2. б", answer(Command.ListNotes, ctx(notes = listOf("а", "б"))).text)
    }

    @Test
    fun preferencesListing() {
        assertEquals("Предпочтений пока нет.", answer(Command.ListPreferences, ctx()).text)
        assertEquals(
            "Предпочтения:\n1. отвечай короче",
            answer(parse("мои предпочтения"), ctx(prefs = listOf("отвечай короче"))).text,
        )
    }

    @Test
    fun searchFindsNotesPreferencesAndHistory() {
        val context = ctx(
            notes = listOf("купить молоко"),
            prefs = listOf("молоко без сахара"),
            history = listOf(HistoryItem(true, "где молоко?"), HistoryItem(false, "в холодильнике")),
        )
        assertEquals(Command.Search("молоко"), parse("найди молоко"))
        val text = answer(Command.Search("молоко"), context).text
        assertTrue(text.contains("Заметка: купить молоко"))
        assertTrue(text.contains("Предпочтение: молоко без сахара"))
        assertTrue(text.contains("Вы: где молоко?"))
        assertTrue(!text.contains("холодильнике"))
    }

    @Test
    fun searchWithoutMatchesSaysSo() {
        assertEquals("Ничего не найдено по запросу «слон».", answer(Command.Search("слон"), ctx()).text)
    }

    @Test
    fun searchWithoutQueryIsUnknown() {
        assertIs<Command.Unknown>(parse("найди"))
    }

    // ---- контекст: повтор ----

    @Test
    fun repeatReturnsLastAssistantMessage() {
        val context = ctx(history = listOf(HistoryItem(false, "Сейчас 09:05."), HistoryItem(true, "повтори")))
        assertEquals(Command.Repeat, parse("повтори"))
        assertEquals("Сейчас 09:05.", answer(Command.Repeat, context).text)
    }

    @Test
    fun repeatWithoutHistoryIsHonest() {
        assertEquals("Пока нечего повторять.", answer(Command.Repeat, ctx()).text)
    }

    // ---- приложения ----

    @Test
    fun openAppMatchesExactAndPartialNames() {
        val context = ctx(apps = listOf(telegram, calendar))
        assertEquals(Command.OpenApp("telegram"), parse("открой telegram"))
        assertEquals(Effect.OpenApp("org.telegram.messenger", "Telegram"), answer(Command.OpenApp("telegram"), context).effect)
        assertEquals(Effect.OpenApp("com.example.calendar", "Календарь"), answer(Command.OpenApp("кален"), context).effect)
    }

    @Test
    fun openAppNotFoundHasNoEffect() {
        val reply = answer(Command.OpenApp("несуществующее"), ctx(apps = listOf(telegram)))
        assertNull(reply.effect)
        assertTrue(reply.text.contains("не найдено"))
    }

    @Test
    fun findAppPrefersExactNameOverPartial() {
        val apps = listOf(AppEntry("Chrome Beta", "beta"), AppEntry("Chrome", "stable"))
        assertEquals("stable", findApp("chrome", apps)?.packageName)
        assertNull(findApp("   ", apps))
    }

    // ---- напоминания ----

    @Test
    fun reminderAtClockTime() {
        assertEquals(Command.ReminderAt(18, 30, "купить хлеб"), parse("напомни в 18:30 купить хлеб"))
        assertEquals(
            Effect.SetAlarm(18, 30, "купить хлеб"),
            answer(Command.ReminderAt(18, 30, "купить хлеб"), ctx()).effect,
        )
    }

    @Test
    fun reminderInMinutesIsRelativeToNow() {
        assertEquals(Command.ReminderIn(10, "выключить чайник"), parse("напомни через 10 минут выключить чайник"))
        assertEquals(
            Effect.SetAlarm(9, 15, "выключить чайник"),
            answer(Command.ReminderIn(10, "выключить чайник"), ctx()).effect,
        )
    }

    @Test
    fun reminderWithInvalidTimeHasNoEffect() {
        assertNull(answer(Command.ReminderAt(25, 0, "x"), ctx()).effect)
        assertNull(answer(Command.ReminderIn(0, "x"), ctx()).effect)
    }

    @Test
    fun reminderWithoutTimeIsUnknown() {
        assertIs<Command.Unknown>(parse("напомни купить хлеб"))
    }
}
