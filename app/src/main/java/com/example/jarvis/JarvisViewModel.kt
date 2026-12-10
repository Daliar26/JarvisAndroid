package com.example.jarvis

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.jarvis.data.ChatMessage
import com.example.jarvis.data.MAX_MESSAGES
import com.example.jarvis.data.MAX_NOTES
import com.example.jarvis.data.Note
import com.example.jarvis.data.NoteKind
import com.example.jarvis.data.Role
import com.example.jarvis.engine.AiEngine
import com.example.jarvis.engine.AppEntry
import com.example.jarvis.engine.Effect
import com.example.jarvis.engine.EngineContext
import com.example.jarvis.engine.HistoryItem
import com.example.jarvis.engine.NewNote
import com.example.jarvis.engine.Reply
import com.example.jarvis.engine.RuleEngine
import com.example.jarvis.settings.Prefs
import com.example.jarvis.storage.ChatStore
import com.example.jarvis.tools.AndroidActions
import com.example.jarvis.voice.Speaker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.util.concurrent.Executors

private const val MAX_PREVIEW_CHARS = 1500

class JarvisViewModel(context: Context) : ViewModel() {
    private val appContext = context.applicationContext
    private val store = ChatStore(appContext.filesDir)
    private val prefs = Prefs(appContext)
    private val engine: AiEngine = RuleEngine()
    /** Один поток записи: порядок сохранений сохраняется, поздний снимок не перезаписывается ранним. */
    private val writer = Executors.newSingleThreadExecutor()

    val engineName: String = engine.name
    val messages = mutableStateListOf<ChatMessage>()
    /** Память: заметки и предпочтения (вид задаётся полем kind). */
    val notes = mutableStateListOf<Note>()
    var busy by mutableStateOf(false)
        private set
    var speaking by mutableStateOf(false)
        private set
    var voiceStatus by mutableStateOf<String?>(null)
        private set
    var speakReplies by mutableStateOf(prefs.speakReplies)
        private set
    var speechRate by mutableFloatStateOf(prefs.speechRate)
        private set

    /** Эффекты для Activity: настройки, таймер, будильник, приложения, выбор файла. */
    val effects = Channel<Effect>(Channel.BUFFERED)

    private var lastId = 0L
    private var apps: List<AppEntry> = emptyList()
    private val speaker = Speaker(
        appContext,
        onStatus = { voiceStatus = it },
        onSpeaking = { speaking = it },
    )

    init {
        // Загрузка с диска и список приложений вне главного потока; ввод заблокирован флагом busy.
        busy = true
        viewModelScope.launch {
            val (loadedMessages, loadedNotes, loadedApps) = withContext(Dispatchers.IO) {
                Triple(
                    store.loadMessages(),
                    store.loadNotes(),
                    runCatching { AndroidActions.installedApps(appContext) }.getOrDefault(emptyList()),
                )
            }
            messages.addAll(loadedMessages)
            notes.addAll(loadedNotes)
            apps = loadedApps
            lastId = maxOf(messages.maxOfOrNull { it.id } ?: 0L, notes.maxOfOrNull { it.id } ?: 0L)
            if (messages.isEmpty()) {
                addMessage(Role.ASSISTANT, "Система запущена. Режим: $engineName. Напишите «помощь».")
            }
            busy = false
        }
    }

    fun send(raw: String) {
        val text = raw.trim()
        if (text.isEmpty() || busy) return
        // Контекст собирается до добавления текущего запроса, чтобы поиск и повтор не видели его самого.
        val context = buildContext()
        addMessage(Role.USER, text)
        busy = true
        viewModelScope.launch {
            val reply: Reply = try {
                withContext(Dispatchers.Default) { engine.respond(text, context) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Reply("Ошибка движка: ${e.message ?: e.javaClass.simpleName}")
            }
            reply.noteToSave?.let { addNote(it) }
            addMessage(Role.ASSISTANT, reply.text)
            reply.effect?.let { effects.send(it) }
            if (speakReplies) speaker.speak(reply.text, speechRate)
            busy = false
        }
    }

    fun importFile(uri: Uri) {
        busy = true
        viewModelScope.launch {
            val (name, result) = withContext(Dispatchers.IO) {
                AndroidActions.displayName(appContext, uri) to AndroidActions.readTextPreview(appContext, uri)
            }
            val text = result.fold(
                onSuccess = { (content, truncated) ->
                    val suffix = if (truncated) "\n… (показано начало файла)" else ""
                    "Файл «$name»:\n${content.take(MAX_PREVIEW_CHARS)}$suffix"
                },
                onFailure = { "Не удалось прочитать файл «$name»: ${it.message}" },
            )
            addMessage(Role.ASSISTANT, text)
            busy = false
        }
    }

    fun addSystemNote(text: String) = addMessage(Role.SYSTEM, text)

    fun deleteMessage(id: Long) {
        messages.removeAll { it.id == id }
        persistMessages()
    }

    fun deleteNote(id: Long) {
        notes.removeAll { it.id == id }
        persistNotes()
    }

    fun clearNotes() {
        notes.clear()
        persistNotes()
    }

    fun clearHistory() {
        messages.clear()
        addMessage(Role.ASSISTANT, "История очищена.")
    }

    fun changeSpeakReplies(enabled: Boolean) {
        speakReplies = enabled
        prefs.speakReplies = enabled
        if (!enabled) speaker.stop()
    }

    fun changeSpeechRate(rate: Float) {
        speechRate = rate.coerceIn(0.5f, 1.5f)
        prefs.speechRate = speechRate
    }

    fun stopSpeaking() = speaker.stop()

    private fun buildContext(): EngineContext = EngineContext(
        now = LocalDateTime.now(),
        notes = notes.filter { it.kind == NoteKind.NOTE }.map { it.text },
        preferences = notes.filter { it.kind == NoteKind.PREFERENCE }.map { it.text },
        history = messages.mapNotNull { m ->
            when (m.role) {
                Role.USER -> HistoryItem(true, m.text)
                Role.ASSISTANT -> HistoryItem(false, m.text)
                Role.SYSTEM -> null
            }
        },
        apps = apps,
    )

    private fun addMessage(role: Role, text: String) {
        messages.add(ChatMessage(nextId(), role, text, System.currentTimeMillis()))
        while (messages.size > MAX_MESSAGES) messages.removeAt(0)
        persistMessages()
    }

    private fun addNote(note: NewNote) {
        notes.add(Note(nextId(), note.text, System.currentTimeMillis(), note.kind))
        while (notes.size > MAX_NOTES) notes.removeAt(0)
        persistNotes()
    }

    private fun nextId(): Long {
        lastId = maxOf(System.currentTimeMillis(), lastId + 1)
        return lastId
    }

    private fun persistMessages() {
        val snapshot = messages.toList()
        writer.execute { store.saveMessages(snapshot) }
    }

    private fun persistNotes() {
        val snapshot = notes.toList()
        writer.execute { store.saveNotes(snapshot) }
    }

    override fun onCleared() {
        speaker.shutdown()
        writer.shutdown()
        effects.close()
    }
}
