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
import com.example.jarvis.data.formatMemoryExport
import com.example.jarvis.engine.AiEngine
import com.example.jarvis.engine.AppEntry
import com.example.jarvis.engine.Command
import com.example.jarvis.engine.DeviceStatus
import com.example.jarvis.engine.Effect
import com.example.jarvis.engine.EngineContext
import com.example.jarvis.engine.HistoryItem
import com.example.jarvis.engine.NewNote
import com.example.jarvis.engine.Reply
import com.example.jarvis.engine.RuleEngine
import com.example.jarvis.engine.parse
import com.example.jarvis.llm.ChatPrompt
import com.example.jarvis.llm.GenParams
import com.example.jarvis.llm.LlamaNative
import com.example.jarvis.llm.LocalModel
import com.example.jarvis.model.RamVerdict
import com.example.jarvis.model.checkRam
import com.example.jarvis.model.modelSizeHint
import com.example.jarvis.settings.Prefs
import com.example.jarvis.storage.ChatStore
import com.example.jarvis.tools.AndroidActions
import com.example.jarvis.update.UpdateCheck
import com.example.jarvis.update.UpdateService
import com.example.jarvis.voice.Speaker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.util.concurrent.Executors

private const val MAX_PREVIEW_CHARS = 1500
private const val PLACEHOLDER = "…"
private const val GENERATION_TIMEOUT_MS = 120_000L
/** Сколько ждать ответа после сигнала остановки, прежде чем признать модель зависшей. */
private const val GIVE_UP_MS = 15_000L
private const val SYSTEM_PROMPT = "Ты — Jarvis, локальный помощник на телефоне. Отвечай по-русски, коротко и по делу."

class JarvisViewModel(context: Context) : ViewModel() {
    private val appContext = context.applicationContext
    private val store = ChatStore(appContext.filesDir)
    private val prefs = Prefs(appContext)
    private val engine: AiEngine = RuleEngine()
    private val modelDir = File(appContext.filesDir, "models")
    private val llm = LocalModel()
    /** Один поток записи: порядок сохранений сохраняется, поздний снимок не перезаписывается ранним. */
    private val writer = Executors.newSingleThreadExecutor()

    /** Название режима для шапки: встроенные команды или модель с её состоянием. */
    val engineName: String
        get() = if (prefs.modelFileName != null) "Модель: $modelStatus" else engine.name
    val messages = mutableStateListOf<ChatMessage>()
    /** Память: заметки и предпочтения (вид задаётся полем kind). */
    val notes = mutableStateListOf<Note>()
    var busy by mutableStateOf(false)
        private set
    var generating by mutableStateOf(false)
        private set
    /** Сколько секунд идёт текущий ответ модели (включая обработку запроса). */
    var generationSeconds by mutableStateOf(0)
        private set
    private var stopRequested = false
    private var timedOut = false
    /** Native-вызов не вернулся даже после остановки: выгружать или заново загружать модель нельзя. */
    private var nativeStuck = false
    var speaking by mutableStateOf(false)
        private set
    var voiceStatus by mutableStateOf<String?>(null)
        private set
    var speakReplies by mutableStateOf(prefs.speakReplies)
        private set
    var speechRate by mutableFloatStateOf(prefs.speechRate)
        private set
    var temperature by mutableFloatStateOf(prefs.temperature)
        private set
    var maxTokens by mutableStateOf(prefs.maxTokens)
        private set
    var contextSize by mutableStateOf(prefs.contextSize)
        private set
    /** Состояние файла модели: импортирована или нет, размер. */
    var modelState by mutableStateOf("не импортирована")
        private set
    /** Состояние в памяти: не загружена, загружается, готова, ошибка. */
    var modelStatus by mutableStateOf("не загружена")
        private set

    /** Эффекты для Activity: настройки, таймер, будильник, приложения, уведомления, экспорт, выбор файла. */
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
            modelState = modelStateText()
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
        // Команды всегда идут в встроенный движок. Всё, что он не понял, отдаётся модели, если она импортирована.
        if (parse(text) is Command.Unknown && prefs.modelFileName != null) {
            answerWithModel(text, context)
            return
        }
        busy = true
        viewModelScope.launch {
            val reply: Reply = try {
                withContext(Dispatchers.Default) { engine.respond(text, context) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Reply("Ошибка движка: ${e.message ?: e.javaClass.simpleName}")
            }
            try {
                reply.noteToSave?.let { addNote(it) }
                addMessage(Role.ASSISTANT, reply.text)
                reply.effect?.let { effects.send(it) }
                if (speakReplies) speaker.speak(reply.text, speechRate)
            } finally {
                busy = false
            }
        }
    }

    /** Ответ модели: сообщение-заглушка заполняется по мере генерации. */
    private fun answerWithModel(text: String, context: EngineContext) {
        busy = true
        generating = true
        stopRequested = false
        timedOut = false
        generationSeconds = 0
        val placeholderId = nextId()
        messages.add(ChatMessage(placeholderId, Role.ASSISTANT, PLACEHOLDER, System.currentTimeMillis()))
        viewModelScope.launch {
            var reason: Int? = null
            var ticker: Job? = null
            var watchdog: Job? = null
            try {
                ensureModelLoaded()
                val prompt = ChatPrompt.build(
                    systemPrompt(context.preferences),
                    context.history,
                    text,
                    maxChars = promptBudgetChars(),
                )
                val params = GenParams(
                    maxTokens = prefs.maxTokens,
                    temperature = prefs.temperature,
                    topP = 0.9f,
                    seed = (System.nanoTime() and 0x7fffffffL).toInt(),
                )
                // Счётчик секунд виден в шапке; через таймаут генерация останавливается сама.
                ticker = viewModelScope.launch {
                    while (true) {
                        delay(1000)
                        generationSeconds++
                    }
                }
                // Стоп, нажатый во время загрузки, не должен запустить генерацию.
                if (stopRequested) {
                    reason = LlamaNative.REASON_CANCELLED
                } else {
                    // Генерация идёт в отдельной задаче: если native-вызов зависнет, интерфейс всё равно освободится.
                    val work = viewModelScope.async(Dispatchers.Default) {
                        llm.generate(prompt, params) { chunk ->
                            viewModelScope.launch(Dispatchers.Main) { appendToMessage(placeholderId, chunk) }
                        }
                    }
                    watchdog = viewModelScope.launch {
                        delay(GENERATION_TIMEOUT_MS)
                        timedOut = true
                        llm.cancel()
                    }
                    reason = withTimeoutOrNull(GENERATION_TIMEOUT_MS + GIVE_UP_MS) { work.await() }
                    if (reason == null) {
                        nativeStuck = true
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val message = e.message ?: e.javaClass.simpleName
                setMessageText(placeholderId, "Не удалось получить ответ модели: $message")
                modelStatus = "ошибка: $message"
            } finally {
                ticker?.cancel()
                watchdog?.cancel()
                finishMessage(placeholderId, reason)
                generating = false
                busy = false
                persistMessages()
            }
        }
    }

    /** Загружает модель, если она ещё не в памяти. Проверяет свободную RAM до загрузки. */
    private suspend fun ensureModelLoaded() {
        if (nativeStuck) error("модель перестала отвечать, перезапустите приложение")
        if (llm.isLoaded) return
        val name = prefs.modelFileName ?: error("модель не импортирована")
        val file = File(modelDir, name)
        if (!file.exists()) error("файл модели не найден, импортируйте его заново")
        val available = withContext(Dispatchers.IO) { AndroidActions.availableRamBytes(appContext) }
        val verdict = checkRam(file.length(), available)
        if (verdict is RamVerdict.NotEnough) {
            error("не хватает памяти: нужно около ${verdict.needMb} МБ, свободно ${verdict.availMb} МБ")
        }
        modelStatus = "загружается…"
        llm.load(file, prefs.contextSize, prefs.threads)
        modelStatus = "загружена"
    }

    /** Ручная загрузка из окна «Модели». */
    fun loadModelNow() {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                ensureModelLoaded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                modelStatus = "ошибка: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy = false
            }
        }
    }

    fun unloadModel() {
        if (generating || nativeStuck) return
        llm.close()
        modelStatus = "не загружена"
    }

    fun stopGeneration() {
        stopRequested = true
        llm.cancel()
    }

    /** Сбрасывает зависший флаг занятости. Идущую генерацию сначала останавливает. */
    fun resetBusy() {
        if (generating) llm.cancel()
        busy = false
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

    /** Импорт GGUF: проверка заголовка и копирование в каталог приложения. Загрузка в память — отдельным шагом. */
    fun importModel(uri: Uri) {
        busy = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { AndroidActions.importGguf(appContext, uri, modelDir) }
            result
                .onSuccess { file ->
                    unloadModel()
                    prefs.modelFileName = file.name
                    addMessage(Role.SYSTEM, "Модель импортирована: ${file.name}. Она загрузится при первом вопросе.")
                }
                .onFailure { addMessage(Role.SYSTEM, "Не удалось импортировать модель: ${it.message}") }
            modelState = modelStateText()
            busy = false
        }
    }

    fun deleteModel() {
        if (generating) return
        unloadModel()
        prefs.modelFileName?.let { File(modelDir, it).delete() }
        prefs.modelFileName = null
        modelState = modelStateText()
        addMessage(Role.SYSTEM, "Модель удалена.")
    }

    fun memoryExportText(): String = formatMemoryExport(notes.toList())

    fun writeExport(uri: Uri, text: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { AndroidActions.writeText(appContext, uri, text) }
            addMessage(
                Role.SYSTEM,
                result.fold(
                    onSuccess = { "Память сохранена в файл." },
                    onFailure = { "Не удалось сохранить файл: ${it.message}" },
                ),
            )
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

    fun changeTemperature(value: Float) {
        temperature = value.coerceIn(0f, 1.5f)
        prefs.temperature = temperature
    }

    fun changeMaxTokens(value: Int) {
        maxTokens = value.coerceIn(32, 1024)
        prefs.maxTokens = maxTokens
    }

    /** Размер контекста задаётся при загрузке, поэтому меняем его только с выгрузкой модели. */
    fun changeContextSize(value: Int) {
        if (generating) return
        contextSize = value.coerceIn(512, 4096)
        prefs.contextSize = contextSize
        unloadModel()
    }

    /** Состояние обновлений: текст для экрана и найденная новая версия. */
    var updateStatus by mutableStateOf(
        "Текущая версия: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}). Проверка не выполнялась."
    )
        private set
    var updateInfo by mutableStateOf<UpdateCheck.Available?>(null)
        private set

    fun checkForUpdate() {
        if (busy) return
        busy = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { UpdateService.check(BuildConfig.VERSION_CODE) }
            when (result) {
                is UpdateCheck.Available -> {
                    updateInfo = result
                    updateStatus = "Доступна версия ${result.versionCode}. Текущая: ${BuildConfig.VERSION_CODE}."
                }
                UpdateCheck.UpToDate -> {
                    updateInfo = null
                    updateStatus = "У вас последняя версия (${BuildConfig.VERSION_CODE})."
                }
                is UpdateCheck.Failed -> {
                    updateInfo = null
                    updateStatus = result.reason
                }
            }
            busy = false
        }
    }

    fun downloadAndInstall() {
        val info = updateInfo ?: return
        if (busy) return
        busy = true
        updateStatus = "Скачиваю версию ${info.versionCode}…"
        viewModelScope.launch {
            val target = File(appContext.cacheDir, "updates/jarvis-update.apk")
            val result = withContext(Dispatchers.IO) { UpdateService.download(info.apkUrl, target) }
            result.fold(
                onSuccess = { file ->
                    updateStatus = "Скачано. Подтвердите установку системным окном."
                    effects.send(Effect.InstallApk(file.absolutePath))
                },
                onFailure = { updateStatus = "Не удалось скачать обновление: ${it.message}" },
            )
            busy = false
        }
    }

    fun stopSpeaking() = speaker.stop()

    private fun systemPrompt(preferences: List<String>): String = buildString {
        append(SYSTEM_PROMPT)
        if (preferences.isNotEmpty()) {
            append("\nУчитывай предпочтения пользователя: ")
            append(preferences.joinToString("; "))
        }
    }

    /** Примерный бюджет символов для промпта: контекст минус ответ, около двух символов на токен. */
    private fun promptBudgetChars(): Int = ((prefs.contextSize - prefs.maxTokens) * 2).coerceAtLeast(256)

    private fun modelStateText(): String {
        val name = prefs.modelFileName ?: return "не импортирована"
        val file = File(modelDir, name)
        if (!file.exists()) {
            prefs.modelFileName = null
            return "не импортирована (файл удалён)"
        }
        return "$name. ${modelSizeHint(file.length())}"
    }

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
        status = DeviceStatus(
            batteryPercent = AndroidActions.batteryPercent(appContext),
            notesCount = notes.count { it.kind == NoteKind.NOTE },
            preferencesCount = notes.count { it.kind == NoteKind.PREFERENCE },
            modelState = "$modelState; в памяти: $modelStatus",
        ),
    )

    private fun appendToMessage(id: Long, chunk: String) {
        val i = messages.indexOfFirst { it.id == id }
        if (i < 0) return
        val old = messages[i]
        val base = if (old.text == PLACEHOLDER) "" else old.text
        messages[i] = old.copy(text = base + chunk)
    }

    private fun setMessageText(id: Long, text: String) {
        val i = messages.indexOfFirst { it.id == id }
        if (i >= 0) messages[i] = messages[i].copy(text = text)
    }

    private fun finishMessage(id: Long, reason: Int?) {
        val i = messages.indexOfFirst { it.id == id }
        if (i < 0) return
        val old = messages[i]
        val seconds = GENERATION_TIMEOUT_MS / 1000
        val text = when {
            old.text == PLACEHOLDER && nativeStuck ->
                "Модель перестала отвечать и не реагирует на стоп. Перезапустите приложение."
            old.text == PLACEHOLDER && timedOut ->
                "Модель не успела ответить за $seconds с. Задайте вопрос короче или уменьшите длину ответа в настройках."
            old.text == PLACEHOLDER && reason == LlamaNative.REASON_CANCELLED -> "[остановлено]"
            old.text == PLACEHOLDER -> "(пустой ответ)"
            timedOut -> old.text + " [остановлено по времени]"
            reason == LlamaNative.REASON_CANCELLED -> old.text + " [остановлено]"
            else -> old.text
        }
        messages[i] = old.copy(text = text)
    }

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
        llm.cancel()
        if (!nativeStuck) llm.close()
        speaker.shutdown()
        writer.shutdown()
        effects.close()
    }
}
