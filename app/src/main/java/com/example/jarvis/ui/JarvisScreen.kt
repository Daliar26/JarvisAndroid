package com.example.jarvis.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.jarvis.JarvisViewModel
import com.example.jarvis.BuildConfig
import com.example.jarvis.data.ChatMessage
import com.example.jarvis.data.Note
import com.example.jarvis.data.NoteKind
import com.example.jarvis.data.Role
import com.example.jarvis.engine.ToolCatalog

/** Действия, которые экран передаёт в Activity: системные окна и диалоги выбора. */
data class ScreenActions(
    val onVoice: () -> Unit,
    val onAttach: () -> Unit,
    val onImportModel: () -> Unit,
    val onExport: () -> Unit,
)

@Composable
fun JarvisScreen(vm: JarvisViewModel, actions: ScreenActions) {
    var input by rememberSaveable { mutableStateOf("") }
    /** Открытый диалог: "", "menu", "memory", "model", "tools", "settings", "confirm_history", "confirm_notes". */
    var dialog by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<ChatMessage?>(null) }
    val listState = rememberLazyListState()

    fun submit() {
        val text = input.trim()
        if (text.isNotEmpty() && !vm.busy) {
            vm.send(text)
            input = ""
        }
    }

    LaunchedEffect(vm.messages.size) {
        if (vm.messages.isNotEmpty()) listState.animateScrollToItem(vm.messages.size - 1)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("JARVIS", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                Text(
                    when {
                        vm.generating -> "${vm.engineName} · отвечаю… ${vm.generationSeconds} с"
                        vm.speaking -> "${vm.engineName} · говорю…"
                        else -> vm.engineName
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { dialog = "menu" }) { Text("Меню") }
        }

        if (vm.busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        }
        vm.voiceStatus?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            items(vm.messages, key = { it.id }) { message ->
                MessageBubble(message, onClick = { selected = it })
            }
        }

        if (vm.speaking) {
            TextButton(onClick = vm::stopSpeaking) { Text("Остановить озвучивание") }
        }

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Введите команду...") },
            maxLines = 4,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
        )
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = actions.onVoice, enabled = !vm.busy) { Text("Голос") }
            OutlinedButton(onClick = actions.onAttach, enabled = !vm.busy) { Text("Файл") }
            if (vm.generating) {
                OutlinedButton(onClick = vm::stopGeneration) { Text("Стоп") }
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = { submit() }, enabled = input.isNotBlank() && !vm.busy) { Text("Отправить") }
        }
    }

    selected?.let { message ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text("Удалить сообщение?") },
            text = { Text(message.text.take(160)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteMessage(message.id)
                    selected = null
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Отмена") } },
        )
    }

    when (dialog) {
        "menu" -> MenuDialog(onOpen = { dialog = it }, onDismiss = { dialog = "" })
        "memory" -> MemoryDialog(vm = vm, onExport = actions.onExport, onDismiss = { dialog = "" })
        "model" -> ModelDialog(vm = vm, onImport = actions.onImportModel, onDismiss = { dialog = "" })
        "tools" -> ToolsDialog(onDismiss = { dialog = "" })
        "update" -> UpdateDialog(vm = vm, onDismiss = { dialog = "" })
        "settings" -> SettingsDialog(
            vm = vm,
            onClearHistory = { dialog = "confirm_history" },
            onClearNotes = { dialog = "confirm_notes" },
            onDismiss = { dialog = "" },
        )
        "confirm_history" -> ConfirmDialog(
            title = "Очистить историю чата?",
            onConfirm = { vm.clearHistory(); dialog = "" },
            onDismiss = { dialog = "" },
        )
        "confirm_notes" -> ConfirmDialog(
            title = "Удалить заметки и предпочтения?",
            onConfirm = { vm.clearNotes(); dialog = "" },
            onDismiss = { dialog = "" },
        )
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, onClick: (ChatMessage) -> Unit) {
    val isUser = message.role == Role.USER
    val isSystem = message.role == Role.SYSTEM
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = when {
                isUser -> MaterialTheme.colorScheme.surfaceVariant
                isSystem -> Color.Transparent
                else -> MaterialTheme.colorScheme.surface
            },
            modifier = Modifier.widthIn(max = 320.dp).clickable { onClick(message) },
        ) {
            Text(
                message.text,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = if (isSystem) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun MenuDialog(onOpen: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Разделы") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onOpen("memory") }, modifier = Modifier.fillMaxWidth()) { Text("Память") }
                OutlinedButton(onClick = { onOpen("model") }, modifier = Modifier.fillMaxWidth()) { Text("Модели") }
                OutlinedButton(onClick = { onOpen("tools") }, modifier = Modifier.fillMaxWidth()) { Text("Инструменты") }
                OutlinedButton(onClick = { onOpen("update") }, modifier = Modifier.fillMaxWidth()) { Text("Обновление") }
                OutlinedButton(onClick = { onOpen("settings") }, modifier = Modifier.fillMaxWidth()) { Text("Настройки") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

@Composable
private fun MemoryDialog(vm: JarvisViewModel, onExport: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Память") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (vm.notes.isEmpty()) {
                    Text("Пока пусто. Напишите «запомни: ...» или «запомни предпочтение: ...».")
                } else {
                    Column(
                        Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        vm.notes.forEach { note -> MemoryRow(note, onDelete = { vm.deleteNote(note.id) }) }
                    }
                }
                OutlinedButton(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("Экспорт в файл") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

@Composable
private fun MemoryRow(note: Note, onDelete: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                if (note.kind == NoteKind.PREFERENCE) "Предпочтение" else "Заметка",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(note.text)
        }
        TextButton(onClick = onDelete) { Text("Удалить") }
    }
}

@Composable
private fun ModelDialog(vm: JarvisViewModel, onImport: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Модели") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Файл: ${vm.modelState}", style = MaterialTheme.typography.bodySmall)
                Text("В памяти: ${vm.modelStatus}", style = MaterialTheme.typography.bodySmall)
                Text(
                    "Выберите GGUF-файл (квантованная модель, например Q4). Заголовок проверяется, " +
                        "файл копируется в приложение. Загрузка в память — при первом вопросе или кнопкой ниже, " +
                        "перед загрузкой проверяется свободная RAM.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onImport, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Импортировать GGUF-файл")
                }
                OutlinedButton(
                    onClick = vm::loadModelNow,
                    enabled = !vm.busy && !vm.generating,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Загрузить в память") }
                OutlinedButton(
                    onClick = vm::unloadModel,
                    enabled = !vm.generating,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Выгрузить из памяти") }
                OutlinedButton(onClick = vm::resetBusy, modifier = Modifier.fillMaxWidth()) {
                    Text("Сбросить зависшее состояние")
                }
                OutlinedButton(
                    onClick = vm::deleteModel,
                    enabled = !vm.generating,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Удалить модель") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

@Composable
private fun ToolsDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Инструменты") },
        text = {
            Column(
                Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ToolCatalog.tools.forEach { tool ->
                    Column {
                        Text("${tool.name} — ${tool.status.label}", style = MaterialTheme.typography.labelLarge)
                        Text(tool.description, style = MaterialTheme.typography.bodySmall)
                        tool.example?.let {
                            Text("Пример: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

@Composable
private fun SettingsDialog(
    vm: JarvisViewModel,
    onClearHistory: () -> Unit,
    onClearNotes: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Настройки") },
        text = {
            Column(
                Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Озвучивать ответы", Modifier.weight(1f))
                    Switch(checked = vm.speakReplies, onCheckedChange = vm::changeSpeakReplies)
                }
                Text("Скорость речи: ${"%.1f".format(vm.speechRate)}x")
                Slider(value = vm.speechRate, onValueChange = vm::changeSpeechRate, valueRange = 0.5f..1.5f)

                Text("Модель", style = MaterialTheme.typography.labelLarge)
                Text("Температура: ${"%.1f".format(vm.temperature)} (0 — без случайности)")
                Slider(value = vm.temperature, onValueChange = vm::changeTemperature, valueRange = 0f..1.5f)
                Text("Длина ответа: ${vm.maxTokens} токенов")
                Slider(
                    value = vm.maxTokens.toFloat(),
                    onValueChange = { vm.changeMaxTokens(it.toInt()) },
                    valueRange = 32f..1024f,
                )
                Text("Контекст: ${vm.contextSize} токенов (применяется при загрузке)")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1024, 2048).forEach { size ->
                        OutlinedButton(
                            onClick = { vm.changeContextSize(size) },
                            enabled = !vm.generating && vm.contextSize != size,
                        ) { Text("$size") }
                    }
                }
                Text(
                    "Распознавание речи использует сервис, установленный в системе; он может работать через интернет.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onClearHistory) { Text("Очистить историю чата") }
                OutlinedButton(onClick = onClearNotes) { Text("Удалить заметки и предпочтения") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } },
    )
}

@Composable
private fun ConfirmDialog(title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text("Это действие нельзя отменить.") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun UpdateDialog(vm: JarvisViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Обновление") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(vm.updateStatus)
                Text(
                    "Обновление берётся из релизов GitHub и ставится системным окном. Сеть используется только " +
                        "после нажатия кнопки. Для проверки репозиторий должен быть публичным.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = vm::checkForUpdate,
                    enabled = !vm.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Проверить обновления") }
                Button(
                    onClick = vm::downloadAndInstall,
                    enabled = !vm.busy && vm.updateInfo != null,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Скачать и установить") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}
