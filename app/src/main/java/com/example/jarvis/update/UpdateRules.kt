package com.example.jarvis.update

/** Результат проверки обновления. */
sealed interface UpdateCheck {
    data class Available(val versionCode: Int, val apkUrl: String, val notes: String) : UpdateCheck
    data object UpToDate : UpdateCheck
    data class Failed(val reason: String) : UpdateCheck
}

/** Номер сборки из тега релиза: "v12" → 12. Другие теги не считаются версиями. */
fun parseTagVersion(tag: String): Int? =
    Regex("^v(\\d+)$").find(tag.trim())?.groupValues?.get(1)?.toIntOrNull()

/** Первый APK среди вложений релиза. Пары: имя файла и ссылка для скачивания. */
fun pickApkUrl(assets: List<Pair<String, String>>): String? =
    assets.firstOrNull { it.first.endsWith(".apk", ignoreCase = true) }?.second

/** Решение по данным релиза: есть ли более новая сборка и можно ли её скачать. */
fun decide(tag: String, assets: List<Pair<String, String>>, current: Int, notes: String): UpdateCheck {
    val remote = parseTagVersion(tag) ?: return UpdateCheck.Failed("неизвестный формат версии в релизе: $tag")
    val apk = pickApkUrl(assets) ?: return UpdateCheck.Failed("в релизе $tag нет APK")
    return if (remote > current) UpdateCheck.Available(remote, apk, notes) else UpdateCheck.UpToDate
}
