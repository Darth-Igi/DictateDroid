/*
 * llm_jni.cpp
 * JNI bridge between LlmNative.kt and llm_core (llama.cpp). Only marshalling in here; the
 * logic lives in llm_core.cpp, which the host test runs as well.
 *
 * This file is part of DictateDroid
 * Licensed under the MIT-License
 */

#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>

#include "llm_core.h"

#define TAG "LlmJni"

namespace {

void log_to_logcat(int level, const char * text) {
    __android_log_write(level == 0 ? ANDROID_LOG_ERROR : ANDROID_LOG_WARN, TAG, text);
}

/* Text crosses JNI as UTF-8 bytes: NewStringUTF aborts on 4-byte UTF-8 (emojis). */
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

}  // namespace


extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM * /*vm*/, void * /*reserved*/) {
    llm::init(log_to_logcat);
    return JNI_VERSION_1_6;
}


/* Loads a GGUF model from an open file descriptor (takes ownership of it). Returns 0 on failure. */
extern "C" JNIEXPORT jlong JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativeLoad(JNIEnv * /*env*/, jobject /*thiz*/, jint fd, jint context_tokens, jint threads, jboolean use_mmap, jboolean use_repack) {
    return reinterpret_cast<jlong>(llm::load_fd(fd, context_tokens, threads, use_mmap == JNI_TRUE, use_repack == JNI_TRUE));
}


/* The token ids of the formatted request, for diagnosis */
extern "C" JNIEXPORT jintArray JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativePromptTokens(JNIEnv * env, jobject /*thiz*/, jlong handle, jbyteArray system_bytes, jbyteArray user_bytes) {
    auto * session = reinterpret_cast<llm::Session *>(handle);
    if (session == nullptr) return nullptr;
    std::string prompt;
    std::vector<int> tokens;
    if (!llm::format_prompt(session, to_string(env, system_bytes), to_string(env, user_bytes), prompt) || !llm::tokenize(session, prompt, tokens)) return nullptr;
    jintArray result = env->NewIntArray(static_cast<jsize>(tokens.size()));
    if (result != nullptr && !tokens.empty()) env->SetIntArrayRegion(result, 0, static_cast<jsize>(tokens.size()), tokens.data());
    return result;
}


/* Generates the answer to (system, user). Returns the UTF-8 answer, or null on failure or cancellation. */
extern "C" JNIEXPORT jbyteArray JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativeGenerate(JNIEnv * env, jobject /*thiz*/, jlong handle, jbyteArray system_bytes, jbyteArray user_bytes, jint max_tokens, jfloat temperature) {
    auto * session = reinterpret_cast<llm::Session *>(handle);
    if (session == nullptr) return nullptr;
    std::string answer;
    if (!llm::generate(session, to_string(env, system_bytes), to_string(env, user_bytes), max_tokens, temperature, answer)) return nullptr;
    return to_bytes(env, answer);
}


/* The request as the model sees it, for diagnosis: the formatted prompt as UTF-8 */
extern "C" JNIEXPORT jbyteArray JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativeFormatPrompt(JNIEnv * env, jobject /*thiz*/, jlong handle, jbyteArray system_bytes, jbyteArray user_bytes) {
    auto * session = reinterpret_cast<llm::Session *>(handle);
    if (session == nullptr) return nullptr;
    std::string prompt;
    if (!llm::format_prompt(session, to_string(env, system_bytes), to_string(env, user_bytes), prompt)) return nullptr;
    return to_bytes(env, prompt);
}


/* Sets thread count, thread pool and CPU binding (see llm_core.h). False when the binding was refused. */
extern "C" JNIEXPORT jboolean JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativeConfigure(JNIEnv * env, jobject /*thiz*/, jlong handle, jint threads, jboolean pooled, jintArray cpu_array) {
    auto * session = reinterpret_cast<llm::Session *>(handle);
    if (session == nullptr) return JNI_FALSE;
    std::vector<int> cpus;
    if (cpu_array != nullptr) {
        const jsize length = env->GetArrayLength(cpu_array);
        std::vector<jint> values(static_cast<size_t>(length));
        if (length > 0) env->GetIntArrayRegion(cpu_array, 0, length, values.data());
        cpus.assign(values.begin(), values.end());
    }
    return llm::configure(session, threads, pooled == JNI_TRUE, cpus) ? JNI_TRUE : JNI_FALSE;
}


/* Statistics of the last generation: prompt tokens, generated tokens, prompt ms, generation ms, ended (1/0), reused prompt tokens */
extern "C" JNIEXPORT jlongArray JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativeStats(JNIEnv * env, jobject /*thiz*/, jlong handle) {
    auto * session = reinterpret_cast<llm::Session *>(handle);
    jlongArray result = env->NewLongArray(6);
    if (session != nullptr && result != nullptr) {
        const llm::Stats & stats = llm::stats(session);
        const jlong values[6] = {stats.prompt_tokens, stats.generated_tokens, stats.prompt_ms, stats.generation_ms, stats.ended ? 1 : 0, stats.reused_tokens};
        env->SetLongArrayRegion(result, 0, 6, values);
    }
    return result;
}


/* Writes the read instruction to a file (see llm_core.h: only right after the read-ahead) */
extern "C" JNIEXPORT jboolean JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativeSavePrefix(JNIEnv * env, jobject /*thiz*/, jlong handle, jbyteArray system_bytes, jbyteArray frame_bytes, jstring path) {
    auto * session = reinterpret_cast<llm::Session *>(handle);
    if (session == nullptr || path == nullptr) return JNI_FALSE;
    const char * path_chars = env->GetStringUTFChars(path, nullptr);
    const bool saved = llm::save_prefix(session, to_string(env, system_bytes), to_string(env, frame_bytes), path_chars);
    env->ReleaseStringUTFChars(path, path_chars);
    return saved ? JNI_TRUE : JNI_FALSE;
}


/* Loads an instruction written by nativeSavePrefix into a fresh session of the same model */
extern "C" JNIEXPORT jboolean JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativeRestorePrefix(JNIEnv * env, jobject /*thiz*/, jlong handle, jstring path) {
    auto * session = reinterpret_cast<llm::Session *>(handle);
    if (session == nullptr || path == nullptr) return JNI_FALSE;
    const char * path_chars = env->GetStringUTFChars(path, nullptr);
    const bool restored = llm::restore_prefix(session, path_chars);
    env->ReleaseStringUTFChars(path, path_chars);
    return restored ? JNI_TRUE : JNI_FALSE;
}


/* Asks a running generation to stop. Safe to call from any thread. */
extern "C" JNIEXPORT void JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativeCancel(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    llm::cancel(reinterpret_cast<llm::Session *>(handle));
}


extern "C" JNIEXPORT void JNICALL
Java_io_github_darthigi_dictatedroid_llm_LlmNative_nativeRelease(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    llm::release(reinterpret_cast<llm::Session *>(handle));
}
