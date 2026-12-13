// Проверка отдачи текста по частям: ни один кусок не должен заканчиваться внутри UTF-8 символа.
// Сборка: g++ -std=c++17 -I<llama>/include -I<llama>/ggml/include -I<jdk>/include utf8_emit_test.cpp -L<build> -ljarvis_llm -Wl,-rpath,<build> -o utf8_emit_test
#include "../../app/src/main/cpp/jarvis_llm.cpp"

#include <cstdio>
#include <random>

int main() {
    const std::string text =
        "Пожалуйста! Если у вас есть еще вопросы, не стесняйтесь задавать. Привет 😀 мир";
    std::mt19937 rng(1);
    for (int trial = 0; trial < 500; ++trial) {
        const size_t holdback = 3;  // длина стоп-строки "</s>" минус один
        std::string out;
        std::string pending;
        size_t i = 0;
        while (i < text.size()) {
            size_t n = 1 + rng() % 5;
            n = std::min(n, text.size() - i);
            pending.append(text, i, n);
            i += n;
            const size_t safe = safe_emit_length(pending, holdback);
            const std::string chunk = pending.substr(0, safe);
            if (utf8_complete_prefix(chunk) != chunk.size()) {
                std::printf("chunk ends inside a character (trial %d)\n", trial);
                return 1;
            }
            out += chunk;
            pending.erase(0, safe);
        }
        out += pending.substr(0, utf8_complete_prefix(pending));
        if (out != text) {
            std::printf("mismatch (trial %d)\n", trial);
            return 1;
        }
    }
    std::printf("UTF-8 emit test passed\n");
    return 0;
}
