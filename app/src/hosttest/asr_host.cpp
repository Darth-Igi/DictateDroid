/*
 * asr_host.cpp
 * Runs the app's speech recognition core (app/src/main/cpp/asr_core.cpp) on the build machine:
 * loads the CPU backend variants from the executable's directory (as the app does from its
 * native library directory), detects nothing itself (the engine comes from the file header,
 * read here the same way the app reads it), loads the model from a file descriptor and
 * transcribes a 16 kHz mono 16-bit WAV file. Fails unless every given word appears in the text.
 *
 *   [ASR_LANGUAGE=en] asr_host <model> <audio.wav> [word …]
 *
 * ASR_LANGUAGE: Whisper's language (default de, "auto" for detection); Parakeet detects it itself.
 *
 * This file is part of DictateDroid (MIT License).
 */

#include "asr_core.h"

#include <fcntl.h>
#include <limits.h>
#include <unistd.h>

#include <algorithm>
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <string>
#include <vector>

/* The rule of SpeechModelType.kt: "ggml" with Whisper's audio context 1500 and text context 448 is Whisper */
static bool engine_of(const char * path, asr::Engine & engine) {
    std::ifstream in(path, std::ios::binary);
    int32_t words[7] = {};
    if (!in.read((char *) words, sizeof(words))) return false;
    if (words[0] != 0x67676d6c) return false;
    engine = (words[2] == 1500 && words[6] == 448) ? asr::Engine::whisper : asr::Engine::parakeet;
    return true;
}

/* Reads the samples of a PCM 16-bit mono 16 kHz WAV file */
static bool read_wav(const char * path, std::vector<float> & samples) {
    std::ifstream in(path, std::ios::binary);
    char riff[12];
    if (!in.read(riff, 12) || memcmp(riff, "RIFF", 4) != 0 || memcmp(riff + 8, "WAVE", 4) != 0) return false;
    uint16_t channels = 0, bits = 0;
    uint32_t rate = 0;
    char id[4];
    uint32_t size;
    while (in.read(id, 4) && in.read((char *) &size, 4)) {
        if (memcmp(id, "fmt ", 4) == 0) {
            std::vector<char> fmt(size);
            in.read(fmt.data(), size);
            memcpy(&channels, fmt.data() + 2, 2);
            memcpy(&rate, fmt.data() + 4, 4);
            memcpy(&bits, fmt.data() + 14, 2);
        } else if (memcmp(id, "data", 4) == 0) {
            if (channels != 1 || rate != 16000 || bits != 16) {
                fprintf(stderr, "need 16 kHz mono 16-bit, got %u Hz, %u channels, %u bits\n", rate, channels, bits);
                return false;
            }
            std::vector<int16_t> pcm(size / 2);
            in.read((char *) pcm.data(), size);
            samples.resize(pcm.size());
            std::transform(pcm.begin(), pcm.end(), samples.begin(), [](int16_t s) { return s / 32768.0f; });
            return true;
        } else {
            in.seekg(size + (size & 1), std::ios::cur);
        }
    }
    return false;
}

static std::string lower(std::string s) {
    std::transform(s.begin(), s.end(), s.begin(), [](unsigned char c) { return (char) tolower(c); });
    return s;
}

int main(int argc, char ** argv) {
    if (argc < 3) {
        fprintf(stderr, "usage: %s <model> <audio.wav> [word …]\n", argv[0]);
        return 2;
    }
    char exe[PATH_MAX];
    const ssize_t n = readlink("/proc/self/exe", exe, sizeof(exe) - 1);
    if (n <= 0) return 2;
    exe[n] = 0;
    std::string dir(exe);
    dir = dir.substr(0, dir.rfind('/'));

    const std::string features = asr::load_backends(dir.c_str());
    printf("CPU backend: %s\n", features.empty() ? "none" : features.c_str());
    if (features.empty()) return 1;

    asr::Engine engine;
    if (!engine_of(argv[1], engine)) {
        fprintf(stderr, "not a Whisper or Parakeet model: %s\n", argv[1]);
        return 1;
    }
    std::vector<float> samples;
    if (!read_wav(argv[2], samples)) {
        fprintf(stderr, "cannot read %s\n", argv[2]);
        return 1;
    }

    using clock = std::chrono::steady_clock;
    auto t0 = clock::now();
    const int fd = open(argv[1], O_RDONLY);
    asr::Model * model = asr::load(engine, fd);
    if (model == nullptr) {
        fprintf(stderr, "model did not load\n");
        return 1;
    }
    auto t1 = clock::now();
    std::string text;
    const char * env_language = getenv("ASR_LANGUAGE");
    std::string language = env_language != nullptr ? env_language : "de";
    const bool ok = asr::transcribe(model, samples.data(), (int) samples.size(),
                                    engine == asr::Engine::whisper && language != "auto" ? language.c_str() : nullptr, text);
    auto t2 = clock::now();
    asr::release(model);
    if (!ok) {
        fprintf(stderr, "transcription failed\n");
        return 1;
    }
    auto ms = [](auto d) { return (long) std::chrono::duration_cast<std::chrono::milliseconds>(d).count(); };
    printf("engine: %s\naudio: %.1f s\nload: %ld ms\nrecognition: %ld ms\ntext: %s\n",
           engine == asr::Engine::whisper ? "whisper" : "parakeet", samples.size() / 16000.0, ms(t1 - t0), ms(t2 - t1), text.c_str());

    int missing = 0;
    for (int i = 3; i < argc; i++) {
        if (lower(text).find(lower(argv[i])) == std::string::npos) {
            fprintf(stderr, "missing word: %s\n", argv[i]);
            missing++;
        }
    }
    return missing == 0 ? 0 : 1;
}
