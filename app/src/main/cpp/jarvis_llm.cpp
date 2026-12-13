// JNI-мост к llama.cpp (закреплённая версия b5636).
// Сессия = одна загруженная модель и один контекст. generate и free сериализуются мьютексом сессии.
// Ошибки передаются в Java как IllegalStateException; из JNI не выбрасываются исключения C++.

#include <jni.h>

#include <algorithm>
#include <atomic>
#include <mutex>
#include <string>
#include <vector>

#include "llama.h"

namespace {

// Причины остановки генерации, возвращаются в Kotlin.
constexpr jint kReasonEnd = 0;        // конец ответа или стоп-строка
constexpr jint kReasonMaxTokens = 1;  // достигнут лимит токенов
constexpr jint kReasonCancelled = 2;  // остановлено пользователем или callback вернул false

struct Session {
    llama_model* model = nullptr;
    llama_context* ctx = nullptr;
    std::atomic<bool> cancel{false};
    std::mutex mutex;
};

std::mutex g_backend_mutex;
bool g_backend_ready = false;

void ensure_backend() {
    std::lock_guard<std::mutex> lock(g_backend_mutex);
    if (!g_backend_ready) {
        llama_backend_init();
        g_backend_ready = true;
    }
}

void throw_state(JNIEnv* env, const char* message) {
    jclass cls = env->FindClass("java/lang/IllegalStateException");
    if (cls != nullptr) {
        env->ThrowNew(cls, message);
    }
}

// Длина префикса, который не заканчивается посреди многобайтового UTF-8 символа.
size_t utf8_complete_prefix(const std::string& s) {
    const size_t n = s.size();
    for (size_t back = 1; back <= 4 && back <= n; ++back) {
        const unsigned char c = static_cast<unsigned char>(s[n - back]);
        if ((c & 0xC0) == 0x80) {
            continue;  // продолжающий байт, ищем лидирующий
        }
        size_t need = 1;
        if (c >= 0xF0) {
            need = 4;
        } else if (c >= 0xE0) {
            need = 3;
        } else if (c >= 0xC0) {
            need = 2;
        }
        return back >= need ? n : n - back;
    }
    return n;
}

// Сколько байт можно отдать сейчас: не больше size-holdback и не посреди UTF-8 символа.
size_t safe_emit_length(const std::string& pending, size_t holdback) {
    size_t limit = pending.size() > holdback ? pending.size() - holdback : 0;
    limit = std::min(limit, utf8_complete_prefix(pending));
    // Граница должна стоять перед начальным байтом символа, а не внутри него.
    while (limit > 0 && limit < pending.size() &&
           (static_cast<unsigned char>(pending[limit]) & 0xC0) == 0x80) {
        --limit;
    }
    return limit;
}

// Строка Java из UTF-8 байт. NewStringUTF не подходит для 4-байтных символов (эмодзи).
jstring make_utf8_jstring(JNIEnv* env, const std::string& bytes) {
    jclass str_cls = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(str_cls, "<init>", "([BLjava/lang/String;)V");
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(bytes.size()));
    env->SetByteArrayRegion(arr, 0, static_cast<jsize>(bytes.size()),
                            reinterpret_cast<const jbyte*>(bytes.data()));
    jstring charset = env->NewStringUTF("UTF-8");
    jstring result = static_cast<jstring>(env->NewObject(str_cls, ctor, arr, charset));
    env->DeleteLocalRef(charset);
    env->DeleteLocalRef(arr);
    env->DeleteLocalRef(str_cls);
    return result;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_example_jarvis_llm_LlamaNative_load(JNIEnv* env, jobject /*thiz*/, jstring jpath,
                                             jint n_ctx, jint n_threads) {
    ensure_backend();
    const char* path = env->GetStringUTFChars(jpath, nullptr);
    if (path == nullptr) {
        return 0;
    }

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0;  // только CPU
    // Веса в обычной памяти, а не через mmap: иначе при нехватке RAM страницы выгружаются и читаются заново.
    mparams.use_mmap = false;
    llama_model* model = llama_model_load_from_file(path, mparams);
    env->ReleaseStringUTFChars(jpath, path);
    if (model == nullptr) {
        throw_state(env, "не удалось загрузить модель: файл повреждён или не подходит этой сборке");
        return 0;
    }

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(n_ctx);
    cparams.n_batch = static_cast<uint32_t>(n_ctx);
    cparams.n_threads = n_threads;
    cparams.n_threads_batch = n_threads;
    llama_context* ctx = llama_init_from_model(model, cparams);
    if (ctx == nullptr) {
        llama_model_free(model);
        throw_state(env, "не удалось создать контекст: не хватает памяти");
        return 0;
    }

    auto* session = new Session();
    session->model = model;
    session->ctx = ctx;
    return reinterpret_cast<jlong>(session);
}

JNIEXPORT jint JNICALL
Java_com_example_jarvis_llm_LlamaNative_generate(JNIEnv* env, jobject /*thiz*/, jlong handle,
                                                 jstring jprompt, jint max_tokens, jfloat temperature,
                                                 jfloat top_p, jint seed, jobjectArray jstops,
                                                 jobject callback) {
    auto* s = reinterpret_cast<Session*>(handle);
    if (s == nullptr) {
        throw_state(env, "модель не загружена");
        return -1;
    }
    std::lock_guard<std::mutex> lock(s->mutex);
    s->cancel.store(false);

    const char* prompt_c = env->GetStringUTFChars(jprompt, nullptr);
    if (prompt_c == nullptr) {
        return -1;
    }
    const std::string prompt(prompt_c);
    env->ReleaseStringUTFChars(jprompt, prompt_c);

    std::vector<std::string> stops;
    const jsize n_stops = jstops != nullptr ? env->GetArrayLength(jstops) : 0;
    for (jsize i = 0; i < n_stops; ++i) {
        auto jstr = static_cast<jstring>(env->GetObjectArrayElement(jstops, i));
        const char* c = env->GetStringUTFChars(jstr, nullptr);
        if (c != nullptr) {
            stops.emplace_back(c);
            env->ReleaseStringUTFChars(jstr, c);
        }
        env->DeleteLocalRef(jstr);
    }
    size_t max_stop = 0;
    for (const auto& st : stops) {
        max_stop = std::max(max_stop, st.size());
    }
    // Хвост текста длиной max_stop-1 не отдаётся сразу: в нём может начинаться стоп-строка.
    const size_t holdback = max_stop > 0 ? max_stop - 1 : 0;

    const llama_vocab* vocab = llama_model_get_vocab(s->model);
    const int32_t needed = -llama_tokenize(vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                                           nullptr, 0, true, true);
    if (needed <= 0) {
        throw_state(env, "не удалось разбить запрос на токены");
        return -1;
    }
    std::vector<llama_token> tokens(static_cast<size_t>(needed));
    const int32_t n_tokens = llama_tokenize(vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                                            tokens.data(), needed, true, true);
    if (n_tokens <= 0) {
        throw_state(env, "не удалось разбить запрос на токены");
        return -1;
    }
    tokens.resize(static_cast<size_t>(n_tokens));

    const int32_t n_ctx = static_cast<int32_t>(llama_n_ctx(s->ctx));
    if (n_tokens + max_tokens > n_ctx) {
        throw_state(env, "запрос слишком длинный для контекста модели");
        return -1;
    }

    // Каждый запрос обрабатывается заново: KV-кэш очищается, история передаётся в промпте.
    llama_memory_clear(llama_get_memory(s->ctx), true);
    // Промпт обрабатывается порциями: между ними проверяется отмена, иначе долгий промпт нельзя остановить.
    constexpr int32_t kPromptChunk = 128;
    for (int32_t pos = 0; pos < n_tokens; pos += kPromptChunk) {
        if (s->cancel.load()) {
            return kReasonCancelled;
        }
        const int32_t count = std::min(kPromptChunk, n_tokens - pos);
        llama_batch chunk = llama_batch_get_one(tokens.data() + pos, count);
        if (llama_decode(s->ctx, chunk) != 0) {
            throw_state(env, "ошибка обработки запроса");
            return -1;
        }
    }

    llama_sampler* sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (temperature <= 0.0f) {
        llama_sampler_chain_add(sampler, llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(sampler, llama_sampler_init_top_p(top_p, 1));
        llama_sampler_chain_add(sampler, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(sampler, llama_sampler_init_dist(static_cast<uint32_t>(seed)));
    }

    jclass cb_cls = env->GetObjectClass(callback);
    jmethodID on_token = env->GetMethodID(cb_cls, "onToken", "(Ljava/lang/String;)Z");
    env->DeleteLocalRef(cb_cls);
    if (on_token == nullptr) {
        llama_sampler_free(sampler);
        return -1;
    }

    // Возвращает false, если Kotlin попросил остановиться или произошло исключение.
    auto emit = [&](const std::string& text) -> bool {
        if (text.empty()) {
            return true;
        }
        jstring js = make_utf8_jstring(env, text);
        const jboolean keep = env->CallBooleanMethod(callback, on_token, js);
        env->DeleteLocalRef(js);
        return env->ExceptionCheck() == JNI_FALSE && keep == JNI_TRUE;
    };

    jint reason = kReasonMaxTokens;
    bool failed = false;
    std::string pending;

    for (jint i = 0; i < max_tokens; ++i) {
        if (s->cancel.load()) {
            reason = kReasonCancelled;
            break;
        }
        const llama_token id = llama_sampler_sample(sampler, s->ctx, -1);
        llama_sampler_accept(sampler, id);
        if (llama_vocab_is_eog(vocab, id)) {
            reason = kReasonEnd;
            break;
        }

        char buf[256];
        int32_t len = llama_token_to_piece(vocab, id, buf, sizeof(buf), 0, true);
        if (len < 0) {
            std::string big(static_cast<size_t>(-len), '\0');
            len = llama_token_to_piece(vocab, id, big.data(), static_cast<int32_t>(big.size()), 0, true);
            if (len > 0) {
                pending.append(big.data(), static_cast<size_t>(len));
            }
        } else if (len > 0) {
            pending.append(buf, static_cast<size_t>(len));
        }

        size_t stop_at = std::string::npos;
        for (const auto& st : stops) {
            const size_t p = pending.find(st);
            if (p != std::string::npos && (stop_at == std::string::npos || p < stop_at)) {
                stop_at = p;
            }
        }
        if (stop_at != std::string::npos) {
            emit(pending.substr(0, stop_at));
            pending.clear();
            reason = kReasonEnd;
            break;
        }

        const size_t safe = safe_emit_length(pending, holdback);
        if (safe > 0) {
            const bool keep_going = emit(pending.substr(0, safe));
            pending.erase(0, safe);
            if (!keep_going) {
                reason = kReasonCancelled;
                break;
            }
        }

        llama_batch next = llama_batch_get_one(const_cast<llama_token*>(&id), 1);
        if (llama_decode(s->ctx, next) != 0) {
            failed = true;
            break;
        }
    }

    if (!failed) {
        // Отдаём оставшийся текст, кроме незавершённого UTF-8 хвоста.
        const size_t tail = utf8_complete_prefix(pending);
        if (tail > 0 && env->ExceptionCheck() == JNI_FALSE) {
            emit(pending.substr(0, tail));
        }
    }

    llama_sampler_free(sampler);
    if (failed) {
        throw_state(env, "ошибка во время генерации");
        return -1;
    }
    return reason;
}

JNIEXPORT void JNICALL
Java_com_example_jarvis_llm_LlamaNative_cancel(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    auto* s = reinterpret_cast<Session*>(handle);
    if (s != nullptr) {
        s->cancel.store(true);
    }
}

JNIEXPORT void JNICALL
Java_com_example_jarvis_llm_LlamaNative_free(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    auto* s = reinterpret_cast<Session*>(handle);
    if (s == nullptr) {
        return;
    }
    {
        std::lock_guard<std::mutex> lock(s->mutex);
        llama_free(s->ctx);
        llama_model_free(s->model);
        s->ctx = nullptr;
        s->model = nullptr;
    }
    delete s;
}

}  // extern "C"
