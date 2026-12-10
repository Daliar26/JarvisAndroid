package com.example.jarvis.storage

import com.example.jarvis.data.ChatMessage
import com.example.jarvis.data.MAX_MESSAGES
import com.example.jarvis.data.MAX_NOTES
import com.example.jarvis.data.Note
import com.example.jarvis.data.NoteKind
import com.example.jarvis.data.Role
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Локальное хранение истории и памяти в JSON (org.json входит в Android SDK, без зависимостей).
 * Вызывается только с одного фонового потока, поэтому синхронизация не нужна.
 */
class ChatStore(dir: File) {
    private val chatFile = File(dir, "chat.json")
    private val notesFile = File(dir, "notes.json")

    fun loadMessages(): List<ChatMessage> =
        readArray(chatFile) { o ->
            ChatMessage(o.getLong("id"), Role.valueOf(o.getString("role")), o.getString("text"), o.getLong("time"))
        }.takeLast(MAX_MESSAGES)

    fun saveMessages(messages: List<ChatMessage>) =
        writeArray(chatFile, messages.takeLast(MAX_MESSAGES)) { m ->
            JSONObject().put("id", m.id).put("role", m.role.name).put("text", m.text).put("time", m.time)
        }

    fun loadNotes(): List<Note> =
        readArray(notesFile) { o ->
            Note(
                o.getLong("id"),
                o.getString("text"),
                o.getLong("time"),
                NoteKind.valueOf(o.optString("kind", NoteKind.NOTE.name)),
            )
        }.takeLast(MAX_NOTES)

    fun saveNotes(notes: List<Note>) =
        writeArray(notesFile, notes.takeLast(MAX_NOTES)) { n ->
            JSONObject()
                .put("id", n.id)
                .put("text", n.text)
                .put("time", n.time)
                .put("kind", n.kind.name)
        }

    /** Повреждённые элементы пропускаются; нечитаемый файл откладывается в .broken, чтобы не потерять его молча. */
    private fun <T> readArray(file: File, parse: (JSONObject) -> T): List<T> {
        if (!file.exists()) return emptyList()
        return try {
            val array = JSONArray(file.readText())
            buildList<T> {
                for (i in 0 until array.length()) {
                    runCatching { parse(array.getJSONObject(i)) }.onSuccess { add(it) }
                }
            }
        } catch (e: Exception) {
            file.renameTo(File(file.path + ".broken"))
            emptyList()
        }
    }

    private fun <T> writeArray(file: File, items: List<T>, toJson: (T) -> JSONObject) {
        val array = JSONArray()
        items.forEach { array.put(toJson(it)) }
        val tmp = File(file.path + ".tmp")
        tmp.writeText(array.toString())
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
