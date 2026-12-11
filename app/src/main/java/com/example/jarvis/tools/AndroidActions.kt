package com.example.jarvis.tools

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.OpenableColumns
import android.provider.Settings
import com.example.jarvis.engine.AppEntry
import com.example.jarvis.engine.SettingsTarget
import java.io.InputStream

/** Только официальные Intent и SAF. Никаких скрытых действий и обхода разрешений. */
object AndroidActions {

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
