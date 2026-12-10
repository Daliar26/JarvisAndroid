package com.example.jarvis.engine

import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RuleEngineTest {
    private val ctx = EngineContext(LocalDateTime.of(2026, 12, 11, 9, 5), emptyList())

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
    fun timerWithoutNumberIsUnknown() {
        assertIs<Command.Unknown>(parse("таймер"))
    }

    @Test
    fun timerOutOfRangeIsRejectedWithoutEffect() {
        val zero = answer(Command.Timer(0), ctx)
        assertNull(zero.effect)
        assertTrue(zero.text.startsWith("Укажите"))
        assertNull(answer(Command.Timer(1441), ctx).effect)
    }

    @Test
    fun validTimerEmitsEffectForAndroidLayer() {
        assertEquals(Effect.SetTimer(5, "Jarvis"), answer(Command.Timer(5), ctx).effect)
    }

    @Test
    fun noteKeepsOriginalCaseAndStripsPrefix() {
        assertEquals(Command.SaveNote("Купить молоко"), parse("Запомни: Купить молоко"))
        assertEquals("Купить молоко", answer(Command.SaveNote("Купить молоко"), ctx).noteToSave)
    }

    @Test
    fun emptyNoteIsUnknown() {
        assertIs<Command.Unknown>(parse("запомни"))
    }

    @Test
    fun notesListingShowsEmptyAndNumberedStates() {
        assertEquals("Заметок пока нет.", answer(Command.ListNotes, ctx).text)
        val withNotes = ctx.copy(notes = listOf("а", "б"))
        assertEquals("Заметки:\n1. а\n2. б", answer(Command.ListNotes, withNotes).text)
    }

    @Test
    fun settingsTargetsAreDetected() {
        assertEquals(Command.OpenSettings(SettingsTarget.BLUETOOTH), parse("открой настройки bluetooth"))
        assertEquals(Command.OpenSettings(SettingsTarget.SOUND), parse("открой настройки звука"))
        assertEquals(Command.OpenSettings(SettingsTarget.WIFI), parse("настройки wi-fi"))
        assertEquals(Command.OpenSettings(SettingsTarget.GENERAL), parse("открой настройки"))
    }

    @Test
    fun timeAndDateUseInjectedClock() {
        assertEquals("Сейчас 09:05.", answer(Command.Time, ctx).text)
        assertEquals("Сегодня 11 декабря 2026, пятница.", answer(Command.Date, ctx).text)
    }

    @Test
    fun fileCommandOpensPickerEffect() {
        assertEquals(Command.PickFile, parse("открой файл"))
        assertEquals(Effect.PickFile, answer(Command.PickFile, ctx).effect)
    }

    @Test
    fun unknownInputIsHonestAboutMissingModel() {
        val reply = answer(parse("расскажи анекдот"), ctx)
        assertTrue(reply.text.contains("помощь"))
        assertTrue(reply.text.contains("Языковая модель не подключена"))
        assertNull(reply.effect)
    }

    @Test
    fun emptyInputIsUnknown() {
        assertIs<Command.Unknown>(parse("   "))
    }
}
