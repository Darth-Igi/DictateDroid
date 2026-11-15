/*
 * llm_host.cpp
 * Runs the app's language-model core on the build machine with a real model.
 *
 *   llm_host <model.gguf> path|fd|fd-nommap|fd-norepack <system.txt> <user.txt> [max_tokens] [temperature] [expected word]
 *
 * Prints the formatted prompt, its first token ids, the answer and the timings.
 * Exit code 0 when an answer was generated.
 */

#include <cstdio>
#include <cstdlib>
#include <fcntl.h>
#include <fstream>
#include <sstream>
#include <string>
#include <thread>
#include <vector>

#include "llm_core.h"

static void log_to_stderr(int level, const char * text) {
    std::fprintf(stderr, "[%s] %s%s", level == 0 ? "error" : "warn", text, (text[0] != '\0' && text[std::string(text).size() - 1] == '\n') ? "" : "\n");
}

static std::string read_file(const char * path) {
    std::ifstream stream(path, std::ios::binary);
    std::stringstream buffer;
    buffer << stream.rdbuf();
    std::string text = buffer.str();
    while (!text.empty() && (text.back() == '\n' || text.back() == '\r')) text.pop_back();
    return text;
}

int main(int argc, char ** argv) {
    if (argc < 5) {
        std::fprintf(stderr, "usage: %s <model.gguf> path|fd|fd-nommap|fd-norepack <system.txt> <user.txt> [max_tokens] [temperature] [expected word]\n", argv[0]);
        return 2;
    }
    const std::string how = argv[2];
    const std::string system = read_file(argv[3]);
    const std::string user = read_file(argv[4]);
    const int max_tokens = argc > 5 ? std::atoi(argv[5]) : 200;
    const float temperature = argc > 6 ? static_cast<float>(std::atof(argv[6])) : 0.2f;
    const int threads = static_cast<int>(std::min(4u, std::max(1u, std::thread::hardware_concurrency())));

    llm::init(log_to_stderr);
    llm::Session * session = nullptr;
    if (how.rfind("fd", 0) == 0) {
        const int fd = open(argv[1], O_RDONLY);
        if (fd < 0) { std::perror("open"); return 1; }
        session = llm::load_fd(fd, 2048, threads, how != "fd-nommap", how != "fd-norepack");
    } else {
        session = llm::load_path(argv[1], 2048, threads);
    }
    if (session == nullptr) { std::fprintf(stderr, "model did not load\n"); return 1; }

    std::string prompt;
    std::vector<int> tokens;
    if (!llm::format_prompt(session, system, user, prompt) || !llm::tokenize(session, prompt, tokens)) {
        std::fprintf(stderr, "prompt could not be formatted\n");
        return 1;
    }
    std::printf("--- prompt (%zu bytes, %zu tokens) ---\n%s\n", prompt.size(), tokens.size(), prompt.c_str());
    std::printf("--- first tokens ---\n");
    for (size_t index = 0; index < tokens.size() && index < 16; index++) std::printf("%d ", tokens[index]);
    std::printf("\n");

    std::string answer;
    const bool ok = llm::generate(session, system, user, max_tokens, temperature, answer);
    const llm::Stats & stats = llm::stats(session);
    std::printf("--- answer (%s, %s) ---\n%s\n", ok ? "ok" : "FAILED", stats.ended ? "model ended" : "hit the token limit", answer.c_str());
    std::printf("--- stats ---\nprompt %ld tokens in %ld ms, generated %ld tokens in %ld ms\n",
                stats.prompt_tokens, stats.prompt_ms, stats.generated_tokens, stats.generation_ms);
    llm::release(session);
    if (!ok) return 1;
    // with an expected word the answer itself is checked, not just that there is one
    if (argc > 7 && answer.find(argv[7]) == std::string::npos) {
        std::fprintf(stderr, "the answer does not contain '%s'\n", argv[7]);
        return 3;
    }
    return 0;
}
