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
#include <sched.h>
#include <unistd.h>

#include "ggml-cpu.h"
#include "llama.h"

namespace llm {

struct Session {
    llama_model * model = nullptr;
    llama_context * context = nullptr;
    const llama_vocab * vocab = nullptr;
    std::atomic<bool> cancelled{false};
    Stats stats;
    /* the tokens whose state is in the context, so a request that starts the same way (the same
       instruction, another dictation) only computes what differs */
    std::vector<llama_token> cached;
    /* worker threads kept between calls, and the CPUs they and the calling thread are bound to */
    ggml_threadpool * pool = nullptr;
    /* pools no longer in use that llama.cpp may still touch once, see retire_pool() */
    std::vector<ggml_threadpool *> retired;
    std::vector<int> cpus;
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

/* Binds the calling thread to the session's CPUs for as long as it lives, then restores what was
   set before. Threads started meanwhile inherit the binding. */
class Binding {
public:
    explicit Binding(const std::vector<int> & cpus) {
        if (cpus.empty()) return;
        if (sched_getaffinity(0, sizeof(previous), &previous) != 0) return;
        cpu_set_t wanted;
        CPU_ZERO(&wanted);
        for (int cpu : cpus) if (cpu >= 0 && cpu < CPU_SETSIZE) CPU_SET(cpu, &wanted);
        bound = sched_setaffinity(0, sizeof(wanted), &wanted) == 0;
    }
    ~Binding() {
        if (bound) sched_setaffinity(0, sizeof(previous), &previous);
    }
    bool bound = false;
private:
    cpu_set_t previous;
};

/* Takes the session's pool out of use without freeing it yet: the CPU backend keeps a pointer to the
   pool it used last and pauses that pool when the next computation comes with another one. Freeing it
   here would let the backend lock a freed mutex (it hung an emulator). */
void retire_pool(Session * session) {
    if (session->pool == nullptr) return;
    llama_detach_threadpool(session->context);
    session->retired.push_back(session->pool);
    session->pool = nullptr;
}

/* Only after a computation with the current setting has run: the backend has let go of the old pools */
void free_retired(Session * session) {
    for (ggml_threadpool * pool : session->retired) ggml_threadpool_free(pool);
    session->retired.clear();
}

void forget(Session * session) {
    session->cached.clear();
    llama_memory_clear(llama_get_memory(session->context), true);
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

        // keep what the context already holds of this request; at least the last token is computed anew,
        // because its result is what the answer starts from
        int32_t common = 0;
        const int32_t limit = std::min(count - 1, static_cast<int32_t>(session->cached.size()));
        while (common < limit && session->cached[static_cast<size_t>(common)] == tokens[static_cast<size_t>(common)]) common++;
        if (common > 0 && !llama_memory_seq_rm(llama_get_memory(session->context), 0, common, -1)) common = 0;
        if (common == 0) llama_memory_clear(llama_get_memory(session->context), true);
        // until this request is through, the context is in no state to build on
        session->cached.clear();

        const Binding binding(session->cpus);
        const long prompt_start = now_ms();
        const int32_t batch_size = 512;
        for (int32_t offset = common; offset < count; offset += batch_size) {
            const int32_t length = std::min(batch_size, count - offset);
            if (llama_decode(session->context, llama_batch_get_one(tokens.data() + offset, length)) != 0) { forget(session); return false; }
            if (session->cancelled.load()) { forget(session); return false; }
        }
        free_retired(session);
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

        std::vector<llama_token> written;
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
            written.push_back(token);
        }
        llama_sampler_free(sampler);

        if (failed) {
            forget(session);
        } else {
            session->cached = tokens;
            session->cached.insert(session->cached.end(), written.begin(), written.end());
        }

        session->stats.prompt_tokens = count;
        session->stats.reused_tokens = common;
        session->stats.generated_tokens = generated;
        session->stats.prompt_ms = generation_start - prompt_start;
        session->stats.generation_ms = now_ms() - generation_start;
        session->stats.ended = ended;
        return !failed;
    } catch (const std::exception & exception) {
        report(0, exception.what());
        forget(session);
        return false;
    } catch (...) {
        report(0, "Generation threw an unknown exception.");
        forget(session);
        return false;
    }
}


bool configure(Session * session, int threads, bool pooled, const std::vector<int> & cpus) {
    if (session == nullptr) return false;
    threads = std::max(1, threads);
    // more threads than CPUs to run them on would only get in each other's way
    if (!cpus.empty()) threads = std::min(threads, static_cast<int>(cpus.size()));
    retire_pool(session);
    session->cpus.clear();
    llama_set_n_threads(session->context, threads, threads);
    if (!pooled && cpus.empty()) return true;

    // the workers are started while this thread is bound, so they inherit the binding; ggml's own
    // CPU placement is compiled in for glibc only, not for Android
    const Binding binding(cpus);
    struct ggml_threadpool_params params = ggml_threadpool_params_default(threads);
    // the workers sleep between steps instead of spinning: no speed lost in measurements, and nothing
    // burns a core (or the battery) while the model waits
    params.poll = 0;
    session->pool = ggml_threadpool_new(&params);
    if (session->pool == nullptr) {
        report(1, "Unable to create the thread pool, running without one.");
        return cpus.empty();
    }
    llama_attach_threadpool(session->context, session->pool, nullptr);
    if (cpus.empty()) return true;
    if (!binding.bound) {
        report(1, "The system refused the CPU binding, running unbound.");
        return false;
    }
    session->cpus = cpus;
    return true;
}


bool save_prefix(Session * session, const std::string & system, const std::string & frame, const char * path) {
    if (session == nullptr || session->cached.empty()) return false;
    try {
        // what the context must hold: the instruction with the frame of an empty dictation, nothing more
        std::string prompt;
        std::vector<int> ids;
        if (!format_prompt(session, system, frame, prompt) || !tokenize(session, prompt, ids)) return false;
        const std::vector<llama_token> expected(ids.begin(), ids.end());
        if (session->cached != expected) {
            report(1, "Not saving the instruction: the context holds more than the instruction.");
            return false;
        }
        const std::string partial = std::string(path) + ".part";
        if (llama_state_seq_save_file(session->context, partial.c_str(), 0, session->cached.data(), session->cached.size()) == 0) {
            unlink(partial.c_str());
            return false;
        }
        // a file that exists is complete: written under another name, then renamed
        return rename(partial.c_str(), path) == 0;
    } catch (...) {
        return false;
    }
}


bool restore_prefix(Session * session, const char * path) {
    if (session == nullptr) return false;
    forget(session);
    try {
        const int32_t capacity = static_cast<int32_t>(llama_n_ctx(session->context));
        std::vector<llama_token> tokens(static_cast<size_t>(capacity));
        size_t count = 0;
        if (llama_state_seq_load_file(session->context, path, 0, tokens.data(), tokens.size(), &count) == 0 || count == 0) {
            forget(session);
            return false;
        }
        tokens.resize(count);
        session->cached = tokens;
        return true;
    } catch (...) {
        forget(session);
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
    // the context first: it is the one holding pointers to the pools
    llama_free(session->context);
    llama_model_free(session->model);
    if (session->pool != nullptr) ggml_threadpool_free(session->pool);
    free_retired(session);
    delete session;
}

}  // namespace llm
