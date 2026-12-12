package com.example.jarvis.update

import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Проверка и загрузка обновлений из релизов GitHub. Запросы идут только по нажатию пользователя.
 * GitHub отдаёт последний релиз без входа только для публичного репозитория.
 */
object UpdateService {
    private const val LATEST_URL = "https://api.github.com/repos/Daliar26/JarvisAndroid/releases/latest"
    private const val TIMEOUT_MS = 15_000

    fun check(currentVersionCode: Int): UpdateCheck {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(LATEST_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            when (val code = conn.responseCode) {
                200 -> parseRelease(conn.inputStream.bufferedReader().use { it.readText() }, currentVersionCode)
                404 -> UpdateCheck.Failed("Релизы недоступны: репозиторий приватный или релизов ещё нет.")
                403 -> UpdateCheck.Failed("GitHub ограничил запросы. Попробуйте позже.")
                else -> UpdateCheck.Failed("Сервер обновлений ответил кодом $code.")
            }
        } catch (e: Exception) {
            UpdateCheck.Failed("Нет связи с сервером обновлений.")
        } finally {
            conn?.disconnect()
        }
    }

    fun parseRelease(json: String, currentVersionCode: Int): UpdateCheck {
        val release = JSONObject(json)
        val assetsJson = release.optJSONArray("assets")
        val assets = buildList {
            if (assetsJson != null) {
                for (i in 0 until assetsJson.length()) {
                    val a = assetsJson.getJSONObject(i)
                    add(a.optString("name") to a.optString("browser_download_url"))
                }
            }
        }
        return decide(
            tag = release.optString("tag_name"),
            assets = assets,
            current = currentVersionCode,
            notes = release.optString("body"),
        )
    }

    /** Скачивает APK во временный файл и переименовывает после полной загрузки. */
    fun download(url: String, target: File): Result<File> = runCatching {
        target.parentFile?.mkdirs()
        val part = File(target.path + ".part")
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
            }
            check(conn.responseCode == 200) { "сервер ответил кодом ${conn.responseCode}" }
            conn.inputStream.use { input -> part.outputStream().use { out -> input.copyTo(out) } }
            if (target.exists()) target.delete()
            check(part.renameTo(target)) { "не удалось сохранить файл" }
            target
        } catch (e: Exception) {
            part.delete()
            throw e
        } finally {
            conn?.disconnect()
        }
    }
}
