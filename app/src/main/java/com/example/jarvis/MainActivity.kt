package com.example.jarvis

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BG = Color(0xFF07131F)
private val PANEL = Color(0xFF102536)
private val CYAN = Color(0xFF35D6C5)
private val WHITE = Color(0xFFEAF4F7)

data class Message(val text: String, val user: Boolean)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        setContent { JarvisApp() }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("ru", "RU")
        }
    }

    private fun speak(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
    }

    @Composable
    private fun JarvisApp() {
        val prefs = remember {
            getSharedPreferences("jarvis_memory", MODE_PRIVATE)
        }

        var memory by remember {
            mutableStateOf(prefs.getString("memory", "") ?: "")
        }

        var input by remember { mutableStateOf("") }

        val messages = remember {
            mutableStateListOf(
                Message("Jarvis запущен. Готов к работе.", false)
            )
        }

        val speechLauncher =
            rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { result ->
                val recognized = result.data
                    ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                    ?.firstOrNull()

                if (!recognized.isNullOrBlank()) {
                    input = recognized
                }
            }

        val permissionLauncher =
            rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) startRecognition(speechLauncher)
            }

        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = CYAN,
                background = BG,
                surface = PANEL,
                onBackground = WHITE,
                onSurface = WHITE
            )
        ) {
            Column(
                Modifier.fillMaxSize().background(BG).padding(16.dp)
            ) {
                Text("JARVIS", color = CYAN, fontSize = 30.sp)
                Text(
                    "LOCAL AI ASSISTANT",
                    color = WHITE.copy(alpha = 0.6f),
                    fontSize = 11.sp
                )

                Spacer(Modifier.height(16.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        startActivity(Intent(Settings.ACTION_SETTINGS))
                    }) {
                        Text("Настройки")
                    }

                    Button(onClick = {
                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            type = "*/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                        }
                        startActivity(intent)
                    }) {
                        Text("Файлы")
                    }
                }

                Spacer(Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages) { message ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement =
                                if (message.user) Arrangement.End
                                else Arrangement.Start
                        ) {
                            Surface(
                                color = if (message.user)
                                    Color(0xFF164B50) else PANEL,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.widthIn(max = 310.dp)
                            ) {
                                Text(
                                    message.text,
                                    color = WHITE,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }

                Text("ЛОКАЛЬНАЯ ПАМЯТЬ", color = CYAN, fontSize = 12.sp)

                OutlinedTextField(
                    value = memory,
                    onValueChange = {
                        memory = it
                        prefs.edit().putString("memory", it).apply()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Заметки и предпочтения") },
                    maxLines = 3
                )

                Spacer(Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.weight(1f)
                            .background(PANEL, RoundedCornerShape(12.dp))
                            .padding(14.dp)
                    ) {
                        BasicTextField(
                            value = input,
                            onValueChange = { input = it },
                            textStyle = TextStyle(
                                color = WHITE,
                                fontSize = 16.sp
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (input.isEmpty()) {
                                    Text(
                                        "Введите команду...",
                                        color = WHITE.copy(alpha = 0.5f)
                                    )
                                }
                                inner()
                            }
                        )
                    }

                    Spacer(Modifier.width(6.dp))

                    Button(onClick = {
                        if (ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            startRecognition(speechLauncher)
                        } else {
                            permissionLauncher.launch(
                                Manifest.permission.RECORD_AUDIO
                            )
                        }
                    }) {
                        Text("🎙")
                    }

                    Spacer(Modifier.width(4.dp))

                    Button(onClick = {
                        val command = input.trim()
                        if (command.isNotEmpty()) {
                            messages.add(Message(command, true))
                            input = ""

                            val answer = LocalAssistant.reply(command, memory)
                            messages.add(Message(answer, false))
                            speak(answer)
                        }
                    }) {
                        Text("➤")
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    "Локальный режим • Без облачного API",
                    color = WHITE.copy(alpha = 0.45f),
                    fontSize = 10.sp
                )
            }
        }
    }

    private fun startRecognition(
        launcher: androidx.activity.result.ActivityResultLauncher<Intent>
    ) {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Скажите команду")
        }

        runCatching { launcher.launch(intent) }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

private object LocalAssistant {
    fun reply(command: String, memory: String): String {
        val q = command.lowercase(Locale.ROOT)

        return when {
            q.contains("привет") ->
                "Здравствуйте. Jarvis готов к работе."

            q.contains("время") ->
                "Сейчас " + SimpleDateFormat(
                    "HH:mm", Locale.getDefault()
                ).format(Date())

            q.contains("дата") ->
                "Сегодня " + SimpleDateFormat(
                    "dd.MM.yyyy", Locale.getDefault()
                ).format(Date())

            q.contains("что ты помнишь") ->
                if (memory.isBlank())
                    "Моя локальная память пока пуста."
                else
                    "В моей памяти: $memory"

            q.contains("настройки") ->
                "Используйте кнопку Настройки."

            q.contains("файл") ->
                "Используйте кнопку Файлы."

            q.contains("запомни") ->
                "Добавьте информацию в поле локальной памяти."

            else ->
                "Команда получена: $command. Для интеллектуальных ответов необходимо подключить локальную языковую модель."
        }
    }
}
