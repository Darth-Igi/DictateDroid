/*
 * asr_core.cpp
 * See asr_core.h. The fd loader comes from Voxscribe's whisper_jni.cpp (MIT, Y20K.org).
 *
 * This file is part of DictateDroid (MIT License).
 */

#include "asr_core.h"

#include <errno.h>
#include <unistd.h>

#include <exception>
#include <mutex>

#include "ggml-backend.h"
#include "parakeet.h"
#include "whisper.h"

namespace asr {

struct Model {
    Engine engine;
    whisper_context * whisper = nullptr;
    parakeet_context * parakeet = nullptr;
};

std::string load_backends(const char * dir) {
    static std::once_flag once;
    static std::string features;
    std::call_once(once, [dir] {
        // On ARM the best variant without SVE: ggml would pick an SVE/SVE2/SME variant on
        // current phones, and with 128-bit vectors those made Whisper about twice as slow as
        // the NEON variants on the ARM test machine (docs/spracherkennung/messung.md).
        // ggml_backend_load refuses a variant the processor cannot run.
        static const char * preferred[] = {
            "libggml-cpu-android_armv8.6_1.so",  // dot product, fp16, Int8 matrix (i8mm)
            "libggml-cpu-android_armv8.2_2.so",  // dot product, fp16
            "libggml-cpu-android_armv8.2_1.so",  // dot product
            "libggml-cpu-android_armv8.0_1.so",  // base set
        };
        bool loaded = false;
        for (const char * name : preferred) {
            const std::string path = std::string(dir) + "/" + name;
            if (access(path.c_str(), R_OK) == 0 && ggml_backend_load(path.c_str()) != nullptr) {
                loaded = true;
                break;
            }
        }
        // elsewhere (x86, the host test) ggml chooses itself
        if (!loaded) {
            ggml_backend_load_all_from_path(dir);
        }
        ggml_backend_reg_t cpu = ggml_backend_reg_by_name("CPU");
        if (cpu == nullptr) {
            return;
        }
        features = "CPU";
        auto get_features = (ggml_backend_get_features_t) ggml_backend_reg_get_proc_address(cpu, "ggml_backend_get_features");
        if (get_features == nullptr) {
            return;
        }
        for (ggml_backend_feature * f = get_features(cpu); f->name != nullptr; f++) {
            // the list also carries build facts ("OPENMP", "REPACK"); keep the instruction sets
            if (std::string(f->value) == "1") {
                features += " ";
                features += f->name;
            }
        }
    });
    return features;
}

/* Model-loader callbacks reading straight from a file descriptor. A path-based load
   (fopen on /proc/self/fd/<fd>) re-opens the file with the app's own credentials, which
   MediaProvider's FUSE layer denies for SAF-granted files on current Android — reading
   the already-granted fd sidesteps that and also works for pipe-backed (streamed) fds.
   Both loaders read strictly sequentially and expect read() to fill each request fully;
   eof() must only turn true once a read has hit the end of the file. */
struct FdLoader {
    int fd;
    bool eof;
};

static size_t fd_read(void * ctx, void * output, size_t read_size) {
    auto * loader = (FdLoader *) ctx;
    size_t total = 0;
    while (total < read_size) {
        const ssize_t n = read(loader->fd, (char *) output + total, read_size - total);
        if (n < 0) {
            if (errno == EINTR) continue;
            // a read error ends the stream — the model's own consistency checks abort the load
            loader->eof = true;
            break;
        }
        if (n == 0) {
            loader->eof = true;
            break;
        }
        total += (size_t) n;
    }
    return total;
}

static bool fd_eof(void * ctx) {
    return ((FdLoader *) ctx)->eof;
}

static void fd_close(void * ctx) {
    close(((FdLoader *) ctx)->fd);
}

Model * load(Engine engine, int fd) {
    FdLoader state = { fd, false };
    auto * model = new Model { engine };
    try {
        if (engine == Engine::whisper) {
            whisper_model_loader loader = {};
            loader.context = &state;
            loader.read = fd_read;
            loader.eof = fd_eof;
            loader.close = fd_close;
            model->whisper = whisper_init_with_params(&loader, whisper_context_default_params());
        } else {
            parakeet_model_loader loader = {};
            loader.context = &state;
            loader.read = fd_read;
            loader.eof = fd_eof;
            loader.close = fd_close;
            parakeet_context_params params = parakeet_context_default_params();
            params.use_gpu = false;
            model->parakeet = parakeet_init_with_params(&loader, params);
        }
    } catch (...) {
        // a C++ exception must not cross the JNI boundary; a model that throws is not usable
    }
    if (model->whisper == nullptr && model->parakeet == nullptr) {
        delete model;
        return nullptr;
    }
    return model;
}

bool transcribe(Model * model, const float * samples, int n_samples, const char * language, std::string & text) {
    text.clear();
    if (model == nullptr) {
        return false;
    }
    // whisper.cpp can throw (e.g. std::out_of_range on a model that loads but has no
    // tensors/vocab — its "empty model for testing" path); report that as a failure
    try {
        if (model->engine == Engine::whisper) {
            // n_threads stays at its default: min(4, hardware cores)
            whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
            params.language         = language;
            params.translate        = false;
            params.no_context       = true;
            params.no_timestamps    = true;
            params.print_special    = false;
            params.print_progress   = false;
            params.print_realtime   = false;
            params.print_timestamps = false;
            if (whisper_full(model->whisper, params, samples, n_samples) != 0) {
                return false;
            }
            const int n = whisper_full_n_segments(model->whisper);
            for (int i = 0; i < n; i++) {
                text += whisper_full_get_segment_text(model->whisper, i);
            }
        } else {
            parakeet_full_params params = parakeet_full_default_params(PARAKEET_SAMPLING_GREEDY);
            if (parakeet_full(model->parakeet, params, samples, n_samples) != 0) {
                return false;
            }
            const int n = parakeet_full_n_segments(model->parakeet);
            for (int i = 0; i < n; i++) {
                if (i > 0) text += " ";
                text += parakeet_full_get_segment_text(model->parakeet, i);
            }
        }
    } catch (...) {
        text.clear();
        return false;
    }
    return true;
}

void release(Model * model) {
    if (model == nullptr) {
        return;
    }
    if (model->whisper != nullptr) whisper_free(model->whisper);
    if (model->parakeet != nullptr) parakeet_free(model->parakeet);
    delete model;
}

}
