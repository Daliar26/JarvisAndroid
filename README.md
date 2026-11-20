# JARVIS ANDROID

Локальная основа Android-помощника.

## Технологии
- Kotlin
- Jetpack Compose
- Material 3
- Android Text-to-Speech
- Android Speech Recognition
- SharedPreferences

## Функции
- Текстовый чат.
- Голосовой ввод.
- Озвучивание ответов.
- Локальная память.
- Открытие системных настроек.
- Выбор файлов.
- Базовые команды даты и времени.

## Сборка
Открой папку в Android Studio.

Требования:
- JDK 17
- Android SDK 35
- Android Gradle Plugin 8.7.3
- Gradle 8.9

После синхронизации:
Build -> Build Bundle(s) / APK(s) -> Build APK(s).

## Ограничения
Это начальная версия, а не полноценная языковая модель.
Для настоящего локального ИИ требуется интеграция модели,
например GGUF через llama.cpp.

Офлайн-распознавание зависит от установленного движка Android.
