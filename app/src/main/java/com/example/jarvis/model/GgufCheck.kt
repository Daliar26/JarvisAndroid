package com.example.jarvis.model

/** Первые 4 байта любого файла GGUF: ASCII "GGUF". Проверка заголовка без загрузки модели. */
private val GGUF_MAGIC = byteArrayOf(0x47, 0x47, 0x55, 0x46)

fun isGgufHeader(header: ByteArray): Boolean =
    header.size >= GGUF_MAGIC.size && GGUF_MAGIC.indices.all { header[it] == GGUF_MAGIC[it] }

/** Ориентировочная подсказка по памяти: размер файла модели в мегабайтах. */
fun modelSizeHint(sizeBytes: Long): String {
    val mb = sizeBytes / (1024 * 1024)
    return "Ориентировочно понадобится около $mb МБ свободной RAM."
}
