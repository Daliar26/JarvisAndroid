# Проверка моста llama.cpp на компьютере

Запускает тот же JNI-мост (`app/src/main/cpp/jarvis_llm.cpp`) и тот же `LlamaNative.kt` на ПК,
без телефона. Нужны: CMake 3.22+, компилятор C++17, JDK с `java` и Kotlin-компилятор.

1. Соберите библиотеку llama.cpp и мост, указав локальный каталог llama.cpp `b5636` и JNI-заголовки:

       cmake -S app/src/main/cpp -B build-host -DJARVIS_LLAMA_DIR=/path/to/llama.cpp \
             -DJARVIS_JNI_INCLUDE=/path/to/jdk/include -DCMAKE_BUILD_TYPE=Release
       cmake --build build-host

2. Создайте крошечную модель со случайными весами (только для проверки моста, ответы будут бессмысленными):

       python3 tools/host-llm-test/make_tiny_gguf.py

3. Скомпилируйте харнесс и запустите проверки:

       kotlinc -jvm-target 17 -d h.jar app/src/main/java/com/example/jarvis/llm/LlamaNative.kt tools/host-llm-test/Harness.kt
       java -Djava.library.path=build-host -cp h.jar:<kotlin-stdlib.jar> HarnessKt testdata/tiny.gguf

Проверяются: загрузка, жадная и вероятностная генерация, детерминированность, стоп-строки, отмена из callback,
ошибка для слишком длинного запроса, ошибка для неверного пути, перезагрузка после освобождения.
Файл `make_tiny_gguf.py` требует пакеты `gguf` и `numpy`.
