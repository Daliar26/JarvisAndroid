package com.example.jarvis.tools

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.OpenableColumns
import android.provider.Settings
import com.example.jarvis.engine.AppEntry
import com.example.jarvis.engine.SettingsTarget
import com.example.jarvis.model.isGgufHeader
import java.io.File
import java.io.InputStream

/** Только официальные Intent, SAF и системные API. Никаких скрытых действий и обхода разрешений. */
object AndroidActions {

    private const val CHANNEL_ID = "jarvis_alerts"

    fun openSettings(context: Context, target: SettingsTarget): Boolean {
        val action = when (target) {
            SettingsTarget.GENERAL -> Settings.ACTION_SETTINGS
            SettingsTarget.SOUND -> Settings.ACTION_SOUND_SETTINGS
            SettingsTarget.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
            SettingsTarget.WIFI -> Settings.ACTION_WIFI_SETTINGS
        }
        return start(context, Intent(action))
    }

    /** Открывает приложение часов с предзаполненным таймером; пользователь подтверждает сам. */
    fun setTimer(context: Context, minutes: Int, label: String): Boolean {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, minutes * 60)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        return start(context, intent)
    }

    /** Напоминание создаётся как будильник на время; подтверждение остаётся за приложением часов. */
    fun setAlarm(context: Context, hour: Int, minute: Int, label: String): Boolean {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        return start(context, intent)
    }

    fun openApp(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return start(context, intent)
    }

    /** Приложения с лаунчер-иконкой. Нужен блок <queries> в манифесте, иначе Android 11+ их не покажет. */
    fun installedApps(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0)
            .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    /** Уведомление на устройстве. Вызывать только после выдачи POST_NOTIFICATIONS на Android 13+. */
    fun notify(context: Context, text: String): Boolean = try {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Jarvis", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setContentTitle("Jarvis")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setAutoCancel(true)
            .build()
        manager.notify(System.currentTimeMillis().toInt(), notification)
        true
    } catch (e: SecurityException) {
        false
    }

    /** Доступная системе оперативная память в байтах. */
    fun availableRamBytes(context: Context): Long {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return info.availMem
    }

    /** Заряд батареи в процентах или null. Sticky-броадкаст, получатель не нужен. */
    fun batteryPercent(context: Context): Int? {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        return if (level >= 0 && scale > 0) level * 100 / scale else null
    }

    /** Запись текста в файл, который пользователь выбрал через системное окно сохранения. */
    fun writeText(context: Context, uri: Uri, text: String): Result<Unit> = runCatching {
        val out = context.contentResolver.openOutputStream(uri) ?: error("файл недоступен для записи")
        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    /**
     * Копирует выбранный GGUF-файл в каталог приложения. Заголовок проверяется до копирования всего файла.
     * Сама модель не загружается в память: инференс пока не подключён.
     */
    fun importGguf(context: Context, uri: Uri, dir: File): Result<File> = runCatching {
        val input = context.contentResolver.openInputStream(uri) ?: error("файл недоступен")
        input.use { ins ->
            val (header, got) = readUpTo(ins, 4)
            require(got == 4 && isGgufHeader(header)) { "это не файл GGUF" }
            dir.mkdirs()
            val name = displayName(context, uri).replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "model.gguf" }
            val target = File(dir, name)
            val tmp = File(dir, "$name.part")
            try {
                tmp.outputStream().use { out ->
                    out.write(header, 0, got)
                    ins.copyTo(out)
                }
                if (!tmp.renameTo(target)) error("не удалось сохранить файл")
            } catch (e: Exception) {
                tmp.delete()
                throw e
            }
            target
        }
    }

    fun displayName(context: Context, uri: Uri): String =
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            ?: uri.lastPathSegment
            ?: "файл"

    /** Читает только начало файла (не более maxBytes), без загрузки всего содержимого. */
    fun readTextPreview(context: Context, uri: Uri, maxBytes: Int = 64 * 1024): Result<Pair<String, Boolean>> =
        runCatching {
            val stream = context.contentResolver.openInputStream(uri) ?: error("файл недоступен")
            val (bytes, total) = stream.use { readUpTo(it, maxBytes) }
            require(bytes.none { it == 0.toByte() }) { "похоже, это не текстовый файл" }
            String(bytes, Charsets.UTF_8) to (total == maxBytes)
        }

    /** Ручной цикл вместо InputStream.readNBytes, которого нет в API 26–32. */
    private fun readUpTo(stream: InputStream, max: Int): Pair<ByteArray, Int> {
        val buffer = ByteArray(max)
        var total = 0
        while (total < max) {
            val n = stream.read(buffer, total, max - total)
            if (n < 0) break
            total += n
        }
        return buffer to total
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
}
