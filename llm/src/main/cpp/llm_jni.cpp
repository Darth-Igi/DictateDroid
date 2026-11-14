/*
 * llm_jni.cpp
 * JNI bridge between LlmNative.kt and llama.cpp
 *
 * This file is part of DictateDroid
 * Licensed under the MIT-License
 */

#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <string>
#include <unistd.h>
#include <vector>

#include "llama.h"

#define TAG "LlmJni"

namespace {

struct Session {
    llama_model * model = nullptr;
    llama_context * context = nullptr;
    const llama_vocab * vocab = nullptr;
    std::atomic<bool> cancelled{false};
    // statistics of the last generation: prompt tokens, generated tokens, prompt ms, generation ms
    jlong stats[4] = {0, 0, 0, 0};
};

/* Routes llama/ggml log lines to logcat. Only warnings and errors: informational lines are
   plentiful, and nothing the model reads or writes is ever logged. */
void log_callback(enum ggml_log_level level, const char * text, void * /*user_data*/) {
    if (level == GGML_LOG_LEVEL_ERROR) {
        __android_log_write(ANDROID_LOG_ERROR, TAG, text);
    } else if (level == GGML_LOG_LEVEL_WARN) {
        __android_log_write(ANDROID_LOG_WARN, TAG, text);
    }
}

std::string to_string(JNIEnv * env, jbyteArray bytes) {
    if (bytes == nullptr) return std::string();
    const jsize length = env->GetArrayLength(bytes);
    std::string result(static_cast<size_t>(length), '\0');
    if (length > 0) env->GetByteArrayRegion(bytes, 0, length, reinterpret_cast<jbyte *>(&result[0]));
    return result;
}

jbyteArray to_bytes(JNIEnv * env, const std::string & text) {
    jbyteArray result = env->NewByteArray(static_cast<jsize>(text.size()));
    if (result != nullptr && !text.empty()) {
        env->SetByteArrayRegion(result, 0, static_cast<jsize>(text.size()), reinterpret_cast<const jbyte *>(text.data()));
    }
    return result;
}

jlong now_ms() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

bool abort_callback(void * data) {
    return static_cast<Session *>(data)->cancelled.load();
}

/* The prompt in the model's own chat format. The system text goes into a system message; the
   built-in templates fold it into the first user turn for models without a system role. */
bool apply_template(const Session * session, const std::string & system, const std::string & user, std::string & prompt) {
    // a model without a chat template in its metadata gets ChatML, the most common format
    const char * model_template = llama_model_chat_template(session->model, nullptr);
    if (model_template == nullptr) model_template = "chatml";
    std::vector<llama_chat_message> messages;
    if (!system.empty()) messages.push_back({"system", system.c_str()});
    messages.push_back({"user", user.c_str()});

    std::vector<char> buffer(2 * (system.size() + user.size()) + 1024);
    int32_t length = llama_chat_apply_template(model_template, messages.data(), messages.size(), true, buffer.data(), static_cast<int32_t>(buffer.size()));
    if (length > static_cast<int32_t>(buffer.size())) {
        buffer.resize(static_cast<size_t>(length) + 1);
        length = llama_chat_apply_template(model_template, messages.data(), messages.size(), true, buffer.data(), static_cast<int32_t>(buffer.size()));
    }
    if (length < 0) {
        // a template the built-in formatter does not know: fall back to ChatML rather than fail
        __android_log_print(ANDROID_LOG_WARN, TAG, "The model's chat template is not supported, using ChatML.");
        length = llama_chat_apply_template("chatml", messages.data(), messages.size(), true, buffer.data(), static_cast<int32_t>(buffer.size()));
        if (length > static_cast<int32_t>(buffer.size())) {
            buffer.resize(static_cast<size_t>(length) + 1);
            length = llama_chat_apply_template("chatml", messages.data(), messages.size(), true, buffer.data(), static_cast<int32_t>(buffer.size()));
        }
        if (length < 0) return false;
    }
    prompt.assign(buffer.data(), static_cast<size_t>(length));
    return true;
}

}  // namespace


extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM * /*vm*/, void * /*reserved*/) {
    llama_log_set(log_callback, nullptr);
    llama_backend_init();
    return JNI_VERSION_1_6;
}


/* Loads a GGUF model from an open file descriptor (takes ownership of it) and creates a context.
   Returns 0 on failure. */
extern "C" JNIEXPORT jlong JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativeLoad(JNIEnv * /*env*/, jobject /*thiz*/, jint fd, jint context_tokens, jint threads) {
    FILE * file = fdopen(fd, "rb");
    if (file == nullptr) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "Unable to open the model file descriptor.");
        close(fd);
        return 0;
    }

    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;
    llama_model * model = nullptr;
    try {
        model = llama_model_load_from_file_ptr(file, model_params);
    } catch (...) {
        model = nullptr;
    }
    // the mapping (or the copied data) outlives the stream
    fclose(file);
    if (model == nullptr) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "Unable to load the model.");
        return 0;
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
        __android_log_print(ANDROID_LOG_ERROR, TAG, "Unable to create the model context.");
        llama_model_free(model);
        return 0;
    }

    auto * session = new Session();
    session->model = model;
    session->context = context;
    session->vocab = llama_model_get_vocab(model);
    llama_set_abort_callback(context, abort_callback, session);
    return reinterpret_cast<jlong>(session);
}


/* Generates the answer to (system, user), both UTF-8. Returns the UTF-8 answer, or null on
   failure or cancellation. Text crosses JNI as bytes: NewStringUTF aborts on 4-byte UTF-8 (emojis). */
extern "C" JNIEXPORT jbyteArray JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativeGenerate(JNIEnv * env, jobject /*thiz*/, jlong handle, jbyteArray system_bytes, jbyteArray user_bytes, jint max_tokens, jfloat temperature) {
    auto * session = reinterpret_cast<Session *>(handle);
    if (session == nullptr) return nullptr;
    session->cancelled.store(false);
    for (jlong & value : session->stats) value = 0;

    const std::string system = to_string(env, system_bytes);
    const std::string user = to_string(env, user_bytes);
    std::string prompt;
    if (!apply_template(session, system, user, prompt)) return nullptr;

    try {
        // tokenize: a first call with no room returns the needed count as a negative number
        int32_t count = -llama_tokenize(session->vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()), nullptr, 0, true, true);
        if (count <= 0) return nullptr;
        std::vector<llama_token> tokens(static_cast<size_t>(count));
        if (llama_tokenize(session->vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()), tokens.data(), count, true, true) < 0) return nullptr;

        const int32_t context_size = static_cast<int32_t>(llama_n_ctx(session->context));
        if (count + max_tokens > context_size) {
            __android_log_print(ANDROID_LOG_ERROR, TAG, "The text is too long for the model context (%d + %d > %d tokens).", count, max_tokens, context_size);
            return nullptr;
        }

        // every request starts from an empty context
        llama_memory_clear(llama_get_memory(session->context), true);

        const jlong prompt_start = now_ms();
        const int32_t batch_size = 512;
        for (int32_t offset = 0; offset < count; offset += batch_size) {
            const int32_t length = std::min(batch_size, count - offset);
            if (llama_decode(session->context, llama_batch_get_one(tokens.data() + offset, length)) != 0) return nullptr;
            if (session->cancelled.load()) return nullptr;
        }
        const jlong generation_start = now_ms();

        llama_sampler * sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
        if (temperature <= 0.0f) {
            llama_sampler_chain_add(sampler, llama_sampler_init_greedy());
        } else {
            llama_sampler_chain_add(sampler, llama_sampler_init_top_k(40));
            llama_sampler_chain_add(sampler, llama_sampler_init_top_p(0.9f, 1));
            llama_sampler_chain_add(sampler, llama_sampler_init_temp(temperature));
            llama_sampler_chain_add(sampler, llama_sampler_init_dist(42));
        }

        std::string answer;
        int32_t generated = 0;
        bool failed = false;
        while (generated < max_tokens) {
            if (session->cancelled.load()) { failed = true; break; }
            llama_token token = llama_sampler_sample(sampler, session->context, -1);
            if (llama_vocab_is_eog(session->vocab, token)) break;
            char piece[256];
            const int32_t piece_length = llama_token_to_piece(session->vocab, token, piece, sizeof(piece), 0, false);
            if (piece_length > 0) answer.append(piece, static_cast<size_t>(piece_length));
            generated++;
            if (llama_decode(session->context, llama_batch_get_one(&token, 1)) != 0) { failed = true; break; }
        }
        llama_sampler_free(sampler);

        session->stats[0] = count;
        session->stats[1] = generated;
        session->stats[2] = generation_start - prompt_start;
        session->stats[3] = now_ms() - generation_start;
        if (failed) return nullptr;
        return to_bytes(env, answer);
    } catch (const std::exception & exception) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "Generation threw: %s", exception.what());
        return nullptr;
    } catch (...) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "Generation threw an unknown exception.");
        return nullptr;
    }
}


/* Statistics of the last generation: prompt tokens, generated tokens, prompt ms, generation ms */
extern "C" JNIEXPORT jlongArray JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativeStats(JNIEnv * env, jobject /*thiz*/, jlong handle) {
    auto * session = reinterpret_cast<Session *>(handle);
    jlongArray result = env->NewLongArray(4);
    if (session != nullptr && result != nullptr) env->SetLongArrayRegion(result, 0, 4, session->stats);
    return result;
}


/* Asks a running generation to stop. Safe to call from any thread. */
extern "C" JNIEXPORT void JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativeCancel(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    auto * session = reinterpret_cast<Session *>(handle);
    if (session != nullptr) session->cancelled.store(true);
}


extern "C" JNIEXPORT void JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativeRelease(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    auto * session = reinterpret_cast<Session *>(handle);
    if (session == nullptr) return;
    llama_free(session->context);
    llama_model_free(session->model);
    delete session;
}
