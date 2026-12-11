package com.example.jarvis.engine

enum class ToolStatus(val label: String) {
    READY("готово"),
    NEEDS_SETUP("требует настройки"),
    NOT_YET("не подключено"),
}

/** Описание инструмента для экрана «Инструменты». example — команда, которую понимает parse(), или null. */
data class ToolSpec(
    val name: String,
    val description: String,
    val status: ToolStatus,
    val example: String?,
)

object ToolCatalog {
    val tools: List<ToolSpec> = listOf(
        ToolSpec("Память", "заметки и предпочтения, поиск, повтор ответа", ToolStatus.READY, "запомни: купить молоко"),
        ToolSpec("Таймер", "открывает приложение часов, подтверждение за вами", ToolStatus.READY, "таймер на 5 минут"),
        ToolSpec("Напоминания", "будильник через приложение часов", ToolStatus.READY, "напомни в 18:30 купить хлеб"),
        ToolSpec("Приложения", "запуск установленного приложения по названию", ToolStatus.READY, "открой telegram"),
        ToolSpec("Настройки", "системные экраны: общие, звук, bluetooth, wi-fi", ToolStatus.READY, "открой настройки блютуз"),
        ToolSpec("Файлы", "показ начала текстового файла", ToolStatus.READY, "открой файл"),
        ToolSpec("Экспорт памяти", "сохранение заметок и предпочтений в текстовый файл", ToolStatus.READY, "экспортируй память"),
        ToolSpec("Уведомления", "уведомление на устройстве, если разрешено", ToolStatus.NEEDS_SETUP, "уведомление: проверить почту"),
        ToolSpec("Состояние", "заряд, число записей, состояние модели", ToolStatus.READY, "состояние"),
        ToolSpec("Модель", "импорт GGUF, загрузка в память, ответы на свободный текст", ToolStatus.NEEDS_SETUP, "модель"),
        ToolSpec("Голосовой ввод", "системный распознаватель; офлайн зависит от телефона", ToolStatus.NEEDS_SETUP, null),
        ToolSpec("Интернет-поиск", "не подключён: нужен провайдер и ключ", ToolStatus.NOT_YET, null),
        ToolSpec("Активация голосом", "не реализована, фонового прослушивания нет", ToolStatus.NOT_YET, null),
        ToolSpec("Список инструментов", "этот список", ToolStatus.READY, "инструменты"),
    )
}

fun renderTools(): String = ToolCatalog.tools.joinToString("\n") { tool ->
    "• ${tool.name} — ${tool.description} [${tool.status.label}]"
}
