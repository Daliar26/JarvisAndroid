package com.example.jarvis

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.FileProvider
import java.io.File
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.jarvis.engine.Effect
import com.example.jarvis.tools.AndroidActions
import com.example.jarvis.ui.JarvisScreen
import com.example.jarvis.ui.JarvisTheme
import com.example.jarvis.ui.ScreenActions

class MainActivity : ComponentActivity() {

    private val vm: JarvisViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                JarvisViewModel(applicationContext) as T
        }
    }

    private var pendingExport: String = ""
    private var pendingNotification: String? = null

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

    private val modelPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importModel(uri)
    }

    private val exportSaver = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) vm.writeExport(uri, pendingExport)
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val text = pendingNotification
        pendingNotification = null
        if (text == null) return@registerForActivityResult
        if (granted) {
            postNotification(text)
        } else {
            vm.addSystemNote("Уведомления запрещены. Разрешите их в настройках приложения.")
        }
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
                    actions = ScreenActions(
                        onVoice = ::startVoice,
                        onAttach = ::pickFile,
                        onImportModel = { modelPicker.launch(arrayOf("*/*")) },
                        onExport = ::prepareExport,
                    ),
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
            is Effect.Notify -> showNotification(effect.text)
            Effect.ExportNotes -> prepareExport()
            Effect.PickFile -> pickFile()
            is Effect.InstallApk -> installUpdate(File(effect.path))
        }
    }

    /** Установка скачанного APK. Сначала проверяется разрешение «установка из этого приложения». */
    private fun installUpdate(apk: File) {
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            vm.addSystemNote(
                "Разрешите установку из этого приложения в открывшихся настройках, " +
                    "затем нажмите «Скачать и установить» ещё раз."
            )
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).setData(Uri.parse("package:$packageName")))
            return
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            vm.addSystemNote("Не найдено приложение для установки APK.")
        }
    }

    private fun showNotification(text: String) {
        val needsPermission = Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            pendingNotification = text
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            postNotification(text)
        }
    }

    private fun postNotification(text: String) {
        if (!AndroidActions.notify(this, text)) {
            vm.addSystemNote("Не удалось показать уведомление.")
        }
    }

    private fun prepareExport() {
        pendingExport = vm.memoryExportText()
        if (pendingExport.isEmpty()) {
            vm.addSystemNote("Памяти пока нет, экспортировать нечего.")
        } else {
            exportSaver.launch("jarvis-memory.txt")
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
