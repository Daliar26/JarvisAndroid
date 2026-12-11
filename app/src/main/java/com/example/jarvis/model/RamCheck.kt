package com.example.jarvis.model

private const val MB = 1024L * 1024L

/** Запас на контекст (KV-кэш) и служебные буферы поверх размера файла. Оценка, не точный расчёт. */
private const val OVERHEAD_BYTES = 300L * MB

sealed interface RamVerdict {
    data object Ok : RamVerdict
    data class NotEnough(val needMb: Long, val availMb: Long) : RamVerdict
}

/** Хватит ли свободной памяти для загрузки модели. Порог — размер файла, +20 % и запас на контекст. */
fun checkRam(fileBytes: Long, availBytes: Long): RamVerdict {
    val need = fileBytes + fileBytes / 5 + OVERHEAD_BYTES
    return if (availBytes >= need) RamVerdict.Ok
    else RamVerdict.NotEnough(needMb = need / MB, availMb = availBytes / MB)
}
