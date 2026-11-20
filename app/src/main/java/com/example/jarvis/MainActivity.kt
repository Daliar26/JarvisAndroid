package com.example.jarvis

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private val engine by lazy { LocalEngine() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var input by remember { mutableStateOf("") }
                val messages = remember { mutableStateListOf("Jarvis: Система запущена.") }
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Text("JARVIS", fontSize = 30.sp)
                    Spacer(Modifier.height(12.dp))
                    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                        items(messages) { Text(it, Modifier.padding(vertical = 8.dp)) }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        BasicTextField(
                            value = input,
                            onValueChange = { input = it },
                            modifier = Modifier.weight(1f).padding(12.dp),
                            decorationBox = { inner ->
                                if (input.isEmpty()) Text("Введите команду...")
                                inner()
                            }
                        )
                        Button(onClick = {
                            val command = input.trim()
                            if (command.isNotEmpty()) {
                                messages.add("Вы: $command")
                                messages.add("Jarvis: " + runCatching {
                                    engine.reply(command)
                                }.getOrElse { "Ошибка движка: ${it.message}" })
                                input = ""
                            }
                        }) { Text("Отправить") }
                    }
                }
            }
        }
    }
}
