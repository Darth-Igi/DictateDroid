/*
 * whisper_jni.cpp
 * Implements the native side of the WhisperBridge
 * A thin JNI layer between WhisperBridge.kt and the vendored whisper.cpp library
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
#include <errno.h>
#include <unistd.h>
#include <exception>
#include <string>
#include "whisper.h"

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
    return JNI_VERSION_1_6;
}


/* Model-loader callbacks reading straight from a file descriptor. A path-based load
   (fopen on /proc/self/fd/<fd>) re-opens the file with the app's own credentials, which
   MediaProvider's FUSE layer denies for SAF-granted files on current Android — reading
   the already-granted fd sidesteps that and also works for pipe-backed (streamed) fds.
   whisper's loader reads strictly sequentially and expects read() to fill each request
   fully; eof() must only turn true once a read has hit the end of the file. */
struct fd_loader_context {
    int fd;
    bool eof;
};

static size_t fd_loader_read(void * ctx, void * output, size_t read_size) {
    struct fd_loader_context * loader_context = (struct fd_loader_context *) ctx;
    size_t total_read = 0;
    while (total_read < read_size) {
        const ssize_t result = read(loader_context->fd, (char *) output + total_read, read_size - total_read);
        if (result < 0) {
            if (errno == EINTR) continue;
            // treat read errors as end of stream — whisper's own consistency checks abort the load
            loader_context->eof = true;
            break;
        }
        if (result == 0) {
            loader_context->eof = true;
            break;
        }
        total_read += (size_t) result;
    }
    return total_read;
}

static bool fd_loader_eof(void * ctx) {
    return ((struct fd_loader_context *) ctx)->eof;
}

static void fd_loader_close(void * ctx) {
    close(((struct fd_loader_context *) ctx)->fd);
}


/* Loads a ggml model from a file descriptor and returns the whisper context as an opaque
   pointer — 0 on failure. Takes ownership of the fd: whisper calls the loader's close
   callback on both the success and the failure path. */
extern "C" JNIEXPORT jlong JNICALL
Java_io_github_darthigi_dictatedroid_WhisperBridge_nativeInit(JNIEnv * env, jobject thiz, jint fd) {
    (void) env;
    (void) thiz;
    struct fd_loader_context loader_context = { fd, false };
    struct whisper_model_loader loader = {};
    loader.context = &loader_context;
    loader.read = fd_loader_read;
    loader.eof = fd_loader_eof;
    loader.close = fd_loader_close;
    struct whisper_context * context = whisper_init_with_params(&loader, whisper_context_default_params());
    return (jlong) context;
}


/* Runs the full transcription and returns the transcript as UTF-8 bytes — null on failure.
   Returns bytes instead of a jstring because NewStringUTF expects modified UTF-8 and can
   abort on 4-byte UTF-8 sequences; the Kotlin side decodes with Charsets.UTF_8. */
extern "C" JNIEXPORT jbyteArray JNICALL
Java_io_github_darthigi_dictatedroid_WhisperBridge_nativeTranscribe(JNIEnv * env, jobject thiz, jlong context_ptr, jfloatArray samples, jstring language) {
    (void) thiz;
    struct whisper_context * context = (struct whisper_context *) context_ptr;

    jfloat * samples_arr = env->GetFloatArrayElements(samples, nullptr);
    const jsize samples_length = env->GetArrayLength(samples);

    // null → auto-detection (whisper_full_params.language: nullptr, "" or "auto" all enable it)
    const char * language_chars = language != nullptr ? env->GetStringUTFChars(language, nullptr) : nullptr;

    // n_threads is left at its default: min(4, hardware cores) — set by whisper_full_default_params
    struct whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.language         = language_chars;
    params.translate        = false;
    params.no_context       = true;
    params.no_timestamps    = true;
    params.print_special    = false;
    params.print_progress   = false;
    params.print_realtime   = false;
    params.print_timestamps = false;

    // whisper.cpp can throw (e.g. std::out_of_range on a model that loads but has no tensors/vocab — its
    // "empty model for testing" path). A C++ exception crossing this JNI boundary would abort the process,
    // so catch it and report failure. Build the transcript inside the try; the JNI cleanup below runs either way.
    std::string transcript;
    int result = -1;
    bool threw = false;
    try {
        result = whisper_full(context, params, samples_arr, samples_length);
        if (result == 0) {
            const int n_segments = whisper_full_n_segments(context);
            for (int i = 0; i < n_segments; i++) {
                transcript += whisper_full_get_segment_text(context, i);
            }
        }
    } catch (const std::exception & exception) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "whisper_full threw: %s", exception.what());
        threw = true;
    } catch (...) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "whisper_full threw an unknown exception.");
        threw = true;
    }

    env->ReleaseFloatArrayElements(samples, samples_arr, JNI_ABORT);
    if (language_chars != nullptr) {
        env->ReleaseStringUTFChars(language, language_chars);
    }

    if (threw) {
        return nullptr;
    }
    if (result != 0) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "whisper_full failed with code %d.", result);
        return nullptr;
    }

    jbyteArray transcript_bytes = env->NewByteArray((jsize) transcript.size());
    env->SetByteArrayRegion(transcript_bytes, 0, (jsize) transcript.size(), (const jbyte *) transcript.data());
    return transcript_bytes;
}


/* Frees the whisper context — safe to call with 0 (whisper_free is NULL-guarded) */
extern "C" JNIEXPORT void JNICALL
Java_io_github_darthigi_dictatedroid_WhisperBridge_nativeRelease(JNIEnv * env, jobject thiz, jlong context_ptr) {
    (void) env;
    (void) thiz;
    whisper_free((struct whisper_context *) context_ptr);
}
