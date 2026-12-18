/*
 * whisper_jni.cpp
 * Implements the native side of the WhisperBridge
 * A thin JNI layer between WhisperBridge.kt and asr_core.cpp (Whisper and Parakeet from the
 * vendored whisper.cpp)
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


#include <jni.h>
#include <android/log.h>
#include <string>
#include "whisper.h"
#include "parakeet.h"
#include "asr_core.h"

#define TAG "whisper_jni"


/* Forwards whisper.cpp/ggml log lines to logcat — without this they go to stderr, which Android discards */
static void log_callback(enum ggml_log_level level, const char * text, void * user_data) {
    (void) user_data;
    int priority;
    switch (level) {
        case GGML_LOG_LEVEL_ERROR: priority = ANDROID_LOG_ERROR; break;
        case GGML_LOG_LEVEL_WARN:  priority = ANDROID_LOG_WARN;  break;
        case GGML_LOG_LEVEL_INFO:  priority = ANDROID_LOG_INFO;  break;
        default:                   priority = ANDROID_LOG_DEBUG; break;
    }
    __android_log_write(priority, TAG, text);
}


/* Installs the log bridge once when libwhisper_jni.so is loaded (whisper_log_set also covers ggml) */
extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM * vm, void * reserved) {
    (void) vm;
    (void) reserved;
    whisper_log_set(log_callback, nullptr);
    parakeet_log_set(log_callback, nullptr);
    return JNI_VERSION_1_6;
}


/* Loads the ggml CPU backend variants from the app's native library directory; returns the
   features of the chosen one, "" when none could be loaded (no model can work then). */
extern "C" JNIEXPORT jstring JNICALL
Java_io_github_darthigi_dictatedroid_WhisperBridge_nativeLoadBackends(JNIEnv * env, jobject thiz, jstring dir) {
    (void) thiz;
    const char * dir_chars = env->GetStringUTFChars(dir, nullptr);
    const std::string features = asr::load_backends(dir_chars);
    env->ReleaseStringUTFChars(dir, dir_chars);
    return env->NewStringUTF(features.c_str());
}


/* Loads a model (engine 0 = Whisper, 1 = Parakeet) from a file descriptor and returns it as
   an opaque pointer — 0 on failure. Takes ownership of the fd. */
extern "C" JNIEXPORT jlong JNICALL
Java_io_github_darthigi_dictatedroid_WhisperBridge_nativeInit(JNIEnv * env, jobject thiz, jint fd, jint engine) {
    (void) env;
    (void) thiz;
    return (jlong) asr::load(engine == 1 ? asr::Engine::parakeet : asr::Engine::whisper, fd);
}


/* Runs the full transcription and returns the transcript as UTF-8 bytes — null on failure.
   Returns bytes instead of a jstring because NewStringUTF expects modified UTF-8 and can
   abort on 4-byte UTF-8 sequences; the Kotlin side decodes with Charsets.UTF_8. */
extern "C" JNIEXPORT jbyteArray JNICALL
Java_io_github_darthigi_dictatedroid_WhisperBridge_nativeTranscribe(JNIEnv * env, jobject thiz, jlong model_ptr, jfloatArray samples, jstring language) {
    (void) thiz;
    jfloat * samples_arr = env->GetFloatArrayElements(samples, nullptr);
    const jsize samples_length = env->GetArrayLength(samples);
    // null → auto-detection (Whisper); Parakeet ignores it
    const char * language_chars = language != nullptr ? env->GetStringUTFChars(language, nullptr) : nullptr;

    std::string transcript;
    const bool ok = asr::transcribe((asr::Model *) model_ptr, samples_arr, samples_length, language_chars, transcript);

    env->ReleaseFloatArrayElements(samples, samples_arr, JNI_ABORT);
    if (language_chars != nullptr) {
        env->ReleaseStringUTFChars(language, language_chars);
    }
    if (!ok) {
        __android_log_write(ANDROID_LOG_ERROR, TAG, "Transcription failed.");
        return nullptr;
    }
    jbyteArray transcript_bytes = env->NewByteArray((jsize) transcript.size());
    env->SetByteArrayRegion(transcript_bytes, 0, (jsize) transcript.size(), (const jbyte *) transcript.data());
    return transcript_bytes;
}


/* Frees the model — safe to call with 0 */
extern "C" JNIEXPORT void JNICALL
Java_io_github_darthigi_dictatedroid_WhisperBridge_nativeRelease(JNIEnv * env, jobject thiz, jlong model_ptr) {
    (void) env;
    (void) thiz;
    asr::release((asr::Model *) model_ptr);
}
