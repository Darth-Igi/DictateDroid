/*
 * llm_core.cpp
 * See llm_core.h
 *
 * This file is part of DictateDroid
 * Licensed under the MIT-License
 */

#include "llm_core.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdio>
#include <unistd.h>

#include "llama.h"

namespace llm {

struct Session {
    llama_model * model = nullptr;
    llama_context * context = nullptr;
    const llama_vocab * vocab = nullptr;
    std::atomic<bool> cancelled{false};
    Stats stats;
};

namespace {

LogFunction log_function = nullptr;

void report(int level, const char * text) {
    if (log_function != nullptr) log_function(level, text);
}

/* Only warnings and errors: informational lines are plentiful, and nothing the model reads
   or writes is ever logged. */
void llama_log(enum ggml_log_level level, const char * text, void * /*user_data*/) {
    if (level == GGML_LOG_LEVEL_ERROR) report(0, text);
    else if (level == GGML_LOG_LEVEL_WARN) report(1, text);
}

long now_ms() {
    return static_cast<long>(std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count());
}

bool abort_callback(void * data) {
    return static_cast<Session *>(data)->cancelled.load();
}

Session * finish_load(llama_model * model, int context_tokens, int threads) {
    if (model == nullptr) {
        report(0, "Unable to load the model.");
        return nullptr;
    }
    llama_context_params context_params = llama_context_default_params();
    context_params.n_ctx = static_cast<uint32_t>(context_tokens);
    context_params.n_batch = 512;
    context_params.n_threads = threads;
    context_params.n_threads_batch = threads;
    context_params.no_perf = true;
    llama_context * context = nullptr;
    try {
        context = llama_init_from_model(model, context_params);
    } catch (...) {
        context = nullptr;
    }
    if (context == nullptr) {
        report(0, "Unable to create the model context.");
        llama_model_free(model);
        return nullptr;
    }
    auto * session = new Session();
    session->model = model;
    session->context = context;
    session->vocab = llama_model_get_vocab(model);
    llama_set_abort_callback(context, abort_callback, session);
    return session;
}

int32_t apply(const char * chat_template, const std::vector<llama_chat_message> & messages, std::vector<char> & buffer) {
    int32_t length = llama_chat_apply_template(chat_template, messages.data(), messages.size(), true, buffer.data(), static_cast<int32_t>(buffer.size()));
    if (length > static_cast<int32_t>(buffer.size())) {
        buffer.resize(static_cast<size_t>(length) + 1);
        length = llama_chat_apply_template(chat_template, messages.data(), messages.size(), true, buffer.data(), static_cast<int32_t>(buffer.size()));
    }
    return length;
}

}  // namespace


void init(LogFunction log) {
    log_function = log;
    llama_log_set(llama_log, nullptr);
    llama_backend_init();
}


Session * load_fd(int fd, int context_tokens, int threads, bool use_mmap, bool use_repack) {
    FILE * file = fdopen(fd, "rb");
    if (file == nullptr) {
        report(0, "Unable to open the model file descriptor.");
        close(fd);
        return nullptr;
    }
    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;
    if (!use_mmap) model_params.load_mode = LLAMA_LOAD_MODE_NONE;
    model_params.use_extra_bufts = use_repack;
    llama_model * model = nullptr;
    try {
        model = llama_model_load_from_file_ptr(file, model_params);
    } catch (...) {
        model = nullptr;
    }
    // the mapping (or the copied data) outlives the stream
    fclose(file);
    return finish_load(model, context_tokens, threads);
}


Session * load_path(const char * path, int context_tokens, int threads, bool use_mmap, bool use_repack) {
    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;
    if (!use_mmap) model_params.load_mode = LLAMA_LOAD_MODE_NONE;
    model_params.use_extra_bufts = use_repack;
    llama_model * model = nullptr;
    try {
        model = llama_model_load_from_file(path, model_params);
    } catch (...) {
        model = nullptr;
    }
    return finish_load(model, context_tokens, threads);
}


/* The system text goes into a system message; the built-in templates fold it into the first
   user turn for models without a system role. */
bool format_prompt(const Session * session, const std::string & system, const std::string & user, std::string & prompt) {
    // a model without a chat template in its metadata gets ChatML, the most common format
    const char * model_template = llama_model_chat_template(session->model, nullptr);
    if (model_template == nullptr) model_template = "chatml";
    std::vector<llama_chat_message> messages;
    if (!system.empty()) messages.push_back({"system", system.c_str()});
    messages.push_back({"user", user.c_str()});

    std::vector<char> buffer(2 * (system.size() + user.size()) + 1024);
    int32_t length = apply(model_template, messages, buffer);
    if (length < 0) {
        // a template the built-in formatter does not know: fall back to ChatML rather than fail
        report(1, "The model's chat template is not supported, using ChatML.");
        length = apply("chatml", messages, buffer);
        if (length < 0) return false;
    }
    prompt.assign(buffer.data(), static_cast<size_t>(length));
    return true;
}


bool tokenize(const Session * session, const std::string & prompt, std::vector<int> & tokens) {
    // a first call with no room returns the needed count as a negative number
    const int32_t count = -llama_tokenize(session->vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()), nullptr, 0, true, true);
    if (count <= 0) return false;
    std::vector<llama_token> ids(static_cast<size_t>(count));
    if (llama_tokenize(session->vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()), ids.data(), count, true, true) < 0) return false;
    tokens.assign(ids.begin(), ids.end());
    return true;
}


bool generate(Session * session, const std::string & system, const std::string & user, int max_tokens, float temperature, std::string & answer) {
    if (session == nullptr) return false;
    session->cancelled.store(false);
    session->stats = Stats();
    answer.clear();

    std::string prompt;
    if (!format_prompt(session, system, user, prompt)) return false;

    try {
        std::vector<int> ids;
        if (!tokenize(session, prompt, ids)) return false;
        std::vector<llama_token> tokens(ids.begin(), ids.end());
        const int32_t count = static_cast<int32_t>(tokens.size());

        const int32_t context_size = static_cast<int32_t>(llama_n_ctx(session->context));
        if (count + max_tokens > context_size) {
            report(0, "The text is too long for the model context.");
            return false;
        }

        // every request starts from an empty context
        llama_memory_clear(llama_get_memory(session->context), true);

        const long prompt_start = now_ms();
        const int32_t batch_size = 512;
        for (int32_t offset = 0; offset < count; offset += batch_size) {
            const int32_t length = std::min(batch_size, count - offset);
            if (llama_decode(session->context, llama_batch_get_one(tokens.data() + offset, length)) != 0) return false;
            if (session->cancelled.load()) return false;
        }
        const long generation_start = now_ms();

        llama_sampler * sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
        if (temperature <= 0.0f) {
            llama_sampler_chain_add(sampler, llama_sampler_init_greedy());
        } else {
            llama_sampler_chain_add(sampler, llama_sampler_init_top_k(40));
            llama_sampler_chain_add(sampler, llama_sampler_init_top_p(0.9f, 1));
            llama_sampler_chain_add(sampler, llama_sampler_init_temp(temperature));
            llama_sampler_chain_add(sampler, llama_sampler_init_dist(42));
        }

        int32_t generated = 0;
        bool failed = false;
        bool ended = false;
        while (generated < max_tokens) {
            if (session->cancelled.load()) { failed = true; break; }
            llama_token token = llama_sampler_sample(sampler, session->context, -1);
            if (llama_vocab_is_eog(session->vocab, token)) { ended = true; break; }
            char piece[256];
            const int32_t piece_length = llama_token_to_piece(session->vocab, token, piece, sizeof(piece), 0, false);
            if (piece_length > 0) answer.append(piece, static_cast<size_t>(piece_length));
            generated++;
            if (llama_decode(session->context, llama_batch_get_one(&token, 1)) != 0) { failed = true; break; }
        }
        llama_sampler_free(sampler);

        session->stats.prompt_tokens = count;
        session->stats.generated_tokens = generated;
        session->stats.prompt_ms = generation_start - prompt_start;
        session->stats.generation_ms = now_ms() - generation_start;
        session->stats.ended = ended;
        return !failed;
    } catch (const std::exception & exception) {
        report(0, exception.what());
        return false;
    } catch (...) {
        report(0, "Generation threw an unknown exception.");
        return false;
    }
}


const Stats & stats(const Session * session) {
    return session->stats;
}


void cancel(Session * session) {
    if (session != nullptr) session->cancelled.store(true);
}


void release(Session * session) {
    if (session == nullptr) return;
    llama_free(session->context);
    llama_model_free(session->model);
    delete session;
}

}  // namespace llm
