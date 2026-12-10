package com.example.jarvis.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.jarvis.JarvisViewModel
import com.example.jarvis.data.ChatMessage
import com.example.jarvis.data.Role

@Composable
fun JarvisScreen(vm: JarvisViewModel, onVoice: () -> Unit, onAttach: () -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showNotes by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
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
            TextButton(onClick = { showNotes = true }) { Text("Заметки") }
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
            items(vm.messages, key = { it.id }) { message -> MessageBubble(message) }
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

    if (showSettings) {
        SettingsDialog(
            vm = vm,
            onDismiss = { showSettings = false },
            onClearHistory = { confirm = "history" },
            onClearNotes = { confirm = "notes" },
        )
    }
    if (showNotes) {
        NotesDialog(vm = vm, onDismiss = { showNotes = false })
    }
    when (confirm) {
        "history" -> ConfirmDialog(
            title = "Очистить историю чата?",
            onConfirm = { vm.clearHistory(); confirm = null },
            onDismiss = { confirm = null },
        )
        "notes" -> ConfirmDialog(
            title = "Удалить все заметки?",
            onConfirm = { vm.clearNotes(); confirm = null },
            onDismiss = { confirm = null },
        )
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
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
            modifier = Modifier.widthIn(max = 320.dp),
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
                OutlinedButton(onClick = onClearNotes) { Text("Удалить все заметки") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } },
    )
}

@Composable
private fun NotesDialog(vm: JarvisViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Заметки") },
        text = {
            if (vm.notes.isEmpty()) {
                Text("Заметок пока нет. Напишите «запомни: ...», чтобы сохранить.")
            } else {
                Column(
                    Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    vm.notes.forEach { note ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(note.text, Modifier.weight(1f))
                            TextButton(onClick = { vm.deleteNote(note.id) }) { Text("Удалить") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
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
