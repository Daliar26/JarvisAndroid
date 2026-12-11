package com.example.jarvis.engine

import com.example.jarvis.data.Note
import com.example.jarvis.data.NoteKind
import com.example.jarvis.data.formatMemoryExport
import com.example.jarvis.model.isGgufHeader
import com.example.jarvis.model.modelSizeHint
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NewFeaturesTest {
    private val ctx = EngineContext(
        now = LocalDateTime.of(2026, 12, 11, 9, 5),
        notes = listOf("купить молоко"),
        preferences = listOf("отвечай короче"),
        history = emptyList(),
        apps = emptyList(),
        status = DeviceStatus(batteryPercent = 80, notesCount = 1, preferencesCount = 1, modelState = "не импортирована"),
    )

    // ---- экспорт памяти ----

    @Test
    fun exportCommandNeedsSomethingToExport() {
        assertEquals(Command.ExportNotes, parse("экспортируй память"))
        assertEquals(Effect.ExportNotes, answer(Command.ExportNotes, ctx).effect)
        val empty = ctx.copy(notes = emptyList(), preferences = emptyList())
        assertNull(answer(Command.ExportNotes, empty).effect)
    }

    @Test
    fun exportTextContainsBothKinds() {
        val text = formatMemoryExport(
            listOf(
                Note(1, "купить молоко", 0, NoteKind.NOTE),
                Note(2, "отвечай короче", 0, NoteKind.PREFERENCE),
            )
        )
        assertTrue(text.contains("1. купить молоко"))
        assertTrue(text.contains("1. отвечай короче"))
        assertEquals("", formatMemoryExport(emptyList()))
    }

    @Test
    fun exportTextMarksEmptySections() {
        val text = formatMemoryExport(listOf(Note(1, "только заметка", 0, NoteKind.NOTE)))
        assertTrue(text.contains("Предпочтения:\n(нет)"))
    }

    // ---- уведомления ----

    @Test
    fun notificationCommandAndEffect() {
        assertEquals(Command.Notify("проверить почту"), parse("уведомление: проверить почту"))
        assertEquals(Effect.Notify("проверить почту"), answer(Command.Notify("проверить почту"), ctx).effect)
        assertIs<Command.Unknown>(parse("уведомление:"))
    }

    // ---- состояние и модель ----

    @Test
    fun statusReportsBatteryAndCounts() {
        assertEquals(Command.DeviceStatus, parse("состояние"))
        val text = answer(Command.DeviceStatus, ctx).text
        assertTrue(text.contains("Заряд: 80%"))
        assertTrue(text.contains("Заметок: 1"))
        assertTrue(text.contains("Предпочтений: 1"))
    }

    @Test
    fun statusWithoutBatteryIsHonest() {
        val text = answer(Command.DeviceStatus, ctx.copy(status = ctx.status.copy(batteryPercent = null))).text
        assertTrue(text.contains("Заряд: неизвестно"))
    }

    @Test
    fun modelCommandsDoNotClaimInference() {
        assertEquals(Command.ShowModel, parse("модель"))
        val text = answer(Command.ShowModel, ctx).text
        assertTrue(text.contains("Инференс пока не подключён"))
    }

    @Test
    fun ggufHeaderCheck() {
        assertTrue(isGgufHeader(byteArrayOf(0x47, 0x47, 0x55, 0x46, 0x03)))
        assertFalse(isGgufHeader(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
        assertFalse(isGgufHeader(byteArrayOf(0x47, 0x47)))
        assertFalse(isGgufHeader(ByteArray(0)))
    }

    @Test
    fun modelSizeHintIsInMegabytes() {
        assertTrue(modelSizeHint(700L * 1024 * 1024).contains("700 МБ"))
    }

    // ---- инструменты: каждый пример должен распознаваться ----

    @Test
    fun everyToolExampleIsRoutedToACommand() {
        for (tool in ToolCatalog.tools) {
            val example = tool.example ?: continue
            assertFalse(parse(example) is Command.Unknown, "пример не распознан: «$example» (${tool.name})")
        }
    }

    @Test
    fun toolsListShowsStatusLabels() {
        val text = renderTools()
        assertTrue(text.contains("Таймер — "))
        assertTrue(text.contains("[не подключено]"))
        assertTrue(text.contains("[требует настройки]"))
        assertEquals(Command.ShowTools, parse("инструменты"))
    }

    // ---- маршрутизация: порядок правил не должен ломать старые команды ----

    @Test
    fun oldCommandsStillRouteAfterNewRules() {
        assertEquals(Command.OpenSettings(SettingsTarget.BLUETOOTH), parse("открой настройки bluetooth"))
        assertEquals(Command.OpenApp("telegram"), parse("открой telegram"))
        assertEquals(Command.Timer(5), parse("таймер на 5 минут"))
        assertEquals(Command.SaveNote("купить молоко"), parse("запомни: купить молоко"))
    }
}
