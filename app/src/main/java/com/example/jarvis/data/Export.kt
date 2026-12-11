package com.example.jarvis.data

/** Текст для экспорта памяти в обычный файл. Пустой список даёт пустую строку. */
fun formatMemoryExport(notes: List<Note>): String {
    if (notes.isEmpty()) return ""
    val notesOnly = notes.filter { it.kind == NoteKind.NOTE }
    val prefs = notes.filter { it.kind == NoteKind.PREFERENCE }
    return buildString {
        appendLine("Jarvis — экспорт памяти")
        appendLine()
        appendLine("Заметки:")
        if (notesOnly.isEmpty()) appendLine("(нет)")
        notesOnly.forEachIndexed { i, n -> appendLine("${i + 1}. ${n.text}") }
        appendLine()
        appendLine("Предпочтения:")
        if (prefs.isEmpty()) appendLine("(нет)")
        prefs.forEachIndexed { i, n -> appendLine("${i + 1}. ${n.text}") }
    }
}
