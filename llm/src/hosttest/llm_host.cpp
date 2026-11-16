/*
 * llm_host.cpp
 * Runs the app's language-model core on the build machine with a real model.
 *
 *   llm_host <model.gguf> path|fd|fd-nommap|fd-norepack|fd-pooled|fd-bound|fd-switch|prepare <system.txt> <user.txt> [max_tokens] [temperature] [expected word]
 *   llm_host <model.gguf> reuse <system.txt> <user.txt> <max_tokens> <temperature> <expected word> <second user.txt> <second expected word>
 *
 * Prints the formatted prompt, its first token ids, the answer and the timings.
 * Exit code 0 when an answer was generated.
 *
 * fd-pooled keeps the worker threads between calls; fd-bound also binds them to the first two CPUs.
 * prepare lets the model read the instruction first, with no dictation and nothing to write, as the app
 * does while the user is still speaking; the request that follows must build on it.
 * fd-switch changes these settings back and forth between requests, as the trial run does.
 * reuse asks two requests with the same instruction one after the other, as two dictations in the
 * same writing mode: the second must build on the first (reused tokens) and still answer correctly.
 */

#include <cstdio>
#include <cstdlib>
#include <fcntl.h>
#include <fstream>
#include <sstream>
#include <string>
#include <thread>
#include <utility>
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
    if (how.rfind("fd", 0) == 0 || how == "reuse" || how == "prepare") {
        const int fd = open(argv[1], O_RDONLY);
        if (fd < 0) { std::perror("open"); return 1; }
        session = llm::load_fd(fd, 2048, threads, how != "fd-nommap", how != "fd-norepack");
    } else {
        session = llm::load_path(argv[1], 2048, threads);
    }
    if (session == nullptr) { std::fprintf(stderr, "model did not load\n"); return 1; }
    if (how == "fd-pooled" && !llm::configure(session, threads, true, {})) { std::fprintf(stderr, "thread pool failed\n"); return 1; }
    if (how == "fd-bound") {
        // a refused binding is no failure of the test (containers may forbid it), a crash would be
        const bool bound = llm::configure(session, threads, true, {0, 1});
        std::printf("--- binding to CPUs 0 and 1: %s ---\n", bound ? "bound" : "refused, running unbound");
    }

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
    if (how == "prepare") {
        std::string nothing;
        if (!llm::generate(session, system, "", 0, 0.0f, nothing) || !nothing.empty()) { std::fprintf(stderr, "preparing failed\n"); return 1; }
        std::printf("--- prepared: read %ld tokens in %ld ms ---\n", llm::stats(session).prompt_tokens, llm::stats(session).prompt_ms);
    }
    const bool ok = llm::generate(session, system, user, max_tokens, temperature, answer);
    const llm::Stats & stats = llm::stats(session);
    if (how == "prepare") {
        std::printf("--- after preparing: reused %ld of %ld prompt tokens ---\n", stats.reused_tokens, stats.prompt_tokens);
        if (stats.reused_tokens <= 0) { std::fprintf(stderr, "the request did not build on the prepared instruction\n"); return 4; }
    }
    std::printf("--- answer (%s, %s) ---\n%s\n", ok ? "ok" : "FAILED", stats.ended ? "model ended" : "hit the token limit", answer.c_str());
    std::printf("--- stats ---\nprompt %ld tokens in %ld ms, generated %ld tokens in %ld ms\n",
                stats.prompt_tokens, stats.prompt_ms, stats.generated_tokens, stats.generation_ms);
    if (!ok) { llm::release(session); return 1; }
    if (how == "fd-switch") {
        // every change replaces or drops a thread pool; nothing may hang and the answer must stay a correct
        // one (not the very same: another number of threads rounds differently and may pick another word)
        const std::vector<std::pair<bool, std::vector<int>>> settings = {{true, {}}, {true, {0}}, {true, {0, 1}}, {true, {4000}}, {false, {}}, {true, {}}, {false, {}}};
        for (const auto & setting : settings) {
            llm::configure(session, threads, setting.first, setting.second);
            for (int round = 0; round < 2; round++) {
                std::string again;
                const bool fine = llm::generate(session, system, user, max_tokens, temperature, again) && llm::stats(session).ended
                    && !again.empty() && (argc <= 7 || again.find(argv[7]) != std::string::npos);
                if (!fine) {
                    std::fprintf(stderr, "after a change of settings the answer failed or lacks the expected word:\n%s\n", again.c_str());
                    llm::release(session);
                    return 5;
                }
            }
        }
        // and a change right before the release, with no computation in between
        llm::configure(session, threads, true, {});
        llm::configure(session, threads, true, {});
        std::printf("--- %zu changes of settings: a correct answer each time ---\n", settings.size());
    }
    // with an expected word the answer itself is checked, not just that there is one
    if (argc > 7 && answer.find(argv[7]) == std::string::npos) {
        std::fprintf(stderr, "the answer does not contain '%s'\n", argv[7]);
        llm::release(session);
        return 3;
    }

    if (how == "reuse") {
        if (argc < 10) { std::fprintf(stderr, "reuse needs a second user text and its expected word\n"); return 2; }
        const std::string second_user = read_file(argv[8]);
        std::string second;
        const bool second_ok = llm::generate(session, system, second_user, max_tokens, temperature, second);
        const llm::Stats second_stats = llm::stats(session);
        std::printf("--- second answer (%s, reused %ld of %ld prompt tokens, read in %ld ms) ---\n%s\n",
                    second_ok ? "ok" : "FAILED", second_stats.reused_tokens, second_stats.prompt_tokens, second_stats.prompt_ms, second.c_str());
        // the same request once more: everything but the last token is still there
        std::string third;
        const bool third_ok = llm::generate(session, system, second_user, max_tokens, temperature, third);
        const llm::Stats third_stats = llm::stats(session);
        std::printf("--- repeated (%s, reused %ld of %ld prompt tokens) ---\n%s\n",
                    third_ok ? "ok" : "FAILED", third_stats.reused_tokens, third_stats.prompt_tokens, third.c_str());
        llm::release(session);

        // and from an empty context, to compare
        const int fresh_fd = open(argv[1], O_RDONLY);
        llm::Session * fresh_session = fresh_fd < 0 ? nullptr : llm::load_fd(fresh_fd, 2048, threads);
        std::string fresh;
        const bool fresh_ok = fresh_session != nullptr && llm::generate(fresh_session, system, second_user, max_tokens, temperature, fresh);
        std::printf("--- second request from an empty context (%s) ---\n%s\n", fresh_ok ? "ok" : "FAILED", fresh.c_str());
        llm::release(fresh_session);

        if (!second_ok || !third_ok || !fresh_ok) return 1;
        if (second_stats.reused_tokens <= 0) { std::fprintf(stderr, "the second request reused nothing\n"); return 4; }
        if (third_stats.reused_tokens != third_stats.prompt_tokens - 1) { std::fprintf(stderr, "the repeated request did not reuse its whole prompt\n"); return 4; }
        for (const std::string * text : {&second, &third, &fresh}) {
            if (text->find(argv[9]) == std::string::npos) { std::fprintf(stderr, "an answer does not contain '%s'\n", argv[9]); return 3; }
        }
        // rounding may differ between one long pass and two shorter ones, so this is reported, not required
        std::printf("--- reused and fresh answers are %s ---\n", second == fresh ? "identical" : "DIFFERENT (both contain the expected word)");
        return 0;
    }

    llm::release(session);
    return 0;
}
