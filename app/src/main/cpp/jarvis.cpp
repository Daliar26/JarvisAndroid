#include <jni.h>
#include <string>
#include <algorithm>
#include <cctype>

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_jarvis_LocalEngine_nativeReply(JNIEnv* env, jobject, jstring input) {
    const char* raw = env->GetStringUTFChars(input, nullptr);
    std::string text = raw ? raw : "";
    if (raw) env->ReleaseStringUTFChars(input, raw);
    std::transform(text.begin(), text.end(), text.begin(),
        [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    std::string answer;
    if (text.find("привет") != std::string::npos)
        answer = "Здравствуйте. Я Jarvis. Чем могу помочь?";
    else if (text.find("кто ты") != std::string::npos)
        answer = "Я Jarvis, помощник Android.";
    else if (text.find("помощь") != std::string::npos)
        answer = "Я Jarvis. Напишите команду.";
    else
        answer = "Команда получена: " + text + ". Локальная языковая модель пока не подключена.";
    return env->NewStringUTF(answer.c_str());
}
