cmake_minimum_required(VERSION 3.22.1)
project(jarvis_llm LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
# Отладочная сборка APK (assembleDebug) передаёт CMAKE_BUILD_TYPE=Debug, а без оптимизации llama.cpp работает в разы медленнее.
set(CMAKE_BUILD_TYPE Release CACHE STRING "Build type" FORCE)
set(CMAKE_C_FLAGS_RELEASE "-O3 -DNDEBUG")
set(CMAKE_CXX_FLAGS_RELEASE "-O3 -DNDEBUG")

# Статические библиотеки llama.cpp линкуются в общий .so: нужен -fPIC (обязательно и для Android).
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# Закреплённая версия llama.cpp. Менять только после проверки сборки и API.
set(JARVIS_LLAMA_TAG "b5636" CACHE STRING "llama.cpp tag")
# Для локальной сборки на хосте можно указать готовый каталог с исходниками llama.cpp.
set(JARVIS_LLAMA_DIR "" CACHE PATH "Local llama.cpp source directory (optional)")
# Для сборки на хосте JNI-заголовки берутся отсюда. На Android jni.h входит в NDK.
set(JARVIS_JNI_INCLUDE "" CACHE PATH "Directory with jni.h (host builds only)")

# Минимальная сборка llama.cpp: только статическая библиотека, без примеров, тестов и curl.
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)

if(JARVIS_LLAMA_DIR)
    add_subdirectory(${JARVIS_LLAMA_DIR} ${CMAKE_BINARY_DIR}/llama)
else()
    include(FetchContent)
    FetchContent_Declare(
        llama
        GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
        GIT_TAG ${JARVIS_LLAMA_TAG}
        GIT_SHALLOW TRUE
    )
    FetchContent_MakeAvailable(llama)
endif()

add_library(jarvis_llm SHARED jarvis_llm.cpp)
target_link_libraries(jarvis_llm PRIVATE llama)
if(JARVIS_JNI_INCLUDE)
    target_include_directories(jarvis_llm PRIVATE ${JARVIS_JNI_INCLUDE})
endif()
target_compile_options(jarvis_llm PRIVATE -Wall -Wextra)
