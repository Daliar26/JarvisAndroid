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
import com.example.jarvis.data.ChatMessage
import com.example.jarvis.data.Note
import com.example.jarvis.data.NoteKind
import com.example.jarvis.data.Role

@Composable
fun JarvisScreen(vm: JarvisViewModel, onVoice: () -> Unit, onAttach: () -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showMemory by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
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
                    if (vm.speaking) "${vm.engineName} · говорю…" else vm.engineName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { showMemory = true }) { Text("Память") }
            TextButton(onClick = { showSettings = true }) { Text("Настройки") }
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
            OutlinedButton(onClick = onVoice, enabled = !vm.busy) { Text("Голос") }
            OutlinedButton(onClick = onAttach, enabled = !vm.busy) { Text("Файл") }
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
    if (showSettings) {
        SettingsDialog(
            vm = vm,
            onDismiss = { showSettings = false },
            onClearHistory = { confirm = "history" },
            onClearNotes = { confirm = "notes" },
        )
    }
    if (showMemory) {
        MemoryDialog(vm = vm, onDismiss = { showMemory = false })
    }
    when (confirm) {
        "history" -> ConfirmDialog(
            title = "Очистить историю чата?",
            onConfirm = { vm.clearHistory(); confirm = null },
            onDismiss = { confirm = null },
        )
        "notes" -> ConfirmDialog(
            title = "Удалить заметки и предпочтения?",
            onConfirm = { vm.clearNotes(); confirm = null },
            onDismiss = { confirm = null },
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
private fun SettingsDialog(
    vm: JarvisViewModel,
    onDismiss: () -> Unit,
    onClearHistory: () -> Unit,
    onClearNotes: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Настройки") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Озвучивать ответы", Modifier.weight(1f))
                    Switch(checked = vm.speakReplies, onCheckedChange = vm::changeSpeakReplies)
                }
                Text("Скорость речи: ${"%.1f".format(vm.speechRate)}x")
                Slider(value = vm.speechRate, onValueChange = vm::changeSpeechRate, valueRange = 0.5f..1.5f)
                Text(
                    "Озвучивание — системный TextToSpeech. Распознавание речи использует сервис, " +
                        "установленный в системе; он может работать через интернет.",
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
private fun MemoryDialog(vm: JarvisViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Память") },
        text = {
            if (vm.notes.isEmpty()) {
                Text("Пока пусто. Напишите «запомни: ...» или «запомни предпочтение: ...».")
            } else {
                Column(
                    Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    vm.notes.forEach { note -> MemoryRow(note, onDelete = { vm.deleteNote(note.id) }) }
                }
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
private fun ConfirmDialog(title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text("Это действие нельзя отменить.") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
