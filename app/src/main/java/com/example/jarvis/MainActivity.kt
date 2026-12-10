package com.example.jarvis

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.jarvis.engine.Effect
import com.example.jarvis.tools.AndroidActions
import com.example.jarvis.ui.JarvisScreen
import com.example.jarvis.ui.JarvisTheme

class MainActivity : ComponentActivity() {

    private val vm: JarvisViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                JarvisViewModel(applicationContext) as T
        }
    }

    /** Системный распознаватель через Intent: не требует RECORD_AUDIO, не даёт гарантий офлайн-работы. */
    private val speechLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == RESULT_OK && !heard.isNullOrBlank()) {
            vm.send(heard)
        } else if (result.resultCode != RESULT_CANCELED) {
            vm.addSystemNote("Речь не распознана. Попробуйте ещё раз.")
        }
    }

    private val filePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFile(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val background = android.graphics.Color.parseColor("#07131F")
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(background),
            navigationBarStyle = SystemBarStyle.dark(background),
        )
        setContent {
            JarvisTheme {
                LaunchedEffect(Unit) {
                    for (effect in vm.effects) handleEffect(effect)
                }
                JarvisScreen(
                    vm = vm,
                    onVoice = ::startVoice,
                    onAttach = ::pickFile,
                )
            }
        }
    }

    private fun handleEffect(effect: Effect) {
        when (effect) {
            is Effect.OpenSettings ->
                if (!AndroidActions.openSettings(this, effect.target)) {
                    vm.addSystemNote("Этот экран настроек недоступен на устройстве.")
                }
            is Effect.SetTimer ->
                if (!AndroidActions.setTimer(this, effect.minutes, effect.label)) {
                    vm.addSystemNote("Приложение часов не найдено.")
                }
            is Effect.SetAlarm ->
                if (!AndroidActions.setAlarm(this, effect.hour, effect.minute, effect.label)) {
                    vm.addSystemNote("Приложение часов не найдено.")
                }
            is Effect.OpenApp ->
                if (!AndroidActions.openApp(this, effect.packageName)) {
                    vm.addSystemNote("Не удалось открыть «${effect.label}».")
                }
            Effect.PickFile -> pickFile()
        }
    }

    private fun startVoice() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Говорите")
        try {
            speechLauncher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            vm.addSystemNote("Распознавание речи не найдено. Установите сервис распознавания речи в настройках.")
        }
    }

    private fun pickFile() {
        filePicker.launch(arrayOf("text/*", "application/json"))
    }
}
