/*
 * asr_core.h
 * The speech recognition core behind WhisperBridge: loads a Whisper or a Parakeet model from
 * a file descriptor and transcribes 16 kHz mono samples. Free of JNI, so the very same code
 * runs in the host test (app/src/hosttest) with real models.
 *
 * This file is part of DictateDroid (MIT License).
 */

#pragma once

#include <string>

namespace asr {

enum class Engine { whisper, parakeet };

struct Model;

/* Loads the CPU backend variant to use from dir: on ARM the best one without SVE that the
   processor supports, elsewhere the one ggml picks among all found in dir. Returns the features of the chosen CPU backend
   ("NEON DOTPROD …"), or an empty string when no CPU backend could be loaded. Call once
   before load(); later calls return the same answer without loading anything again. */
std::string load_backends(const char * dir);

/* Loads a model from fd (taking ownership of it: the fd is closed on success and failure).
   Returns nullptr when the file is not a usable model of that engine. */
Model * load(Engine engine, int fd);

/* Transcribes samples. language (Whisper only): ISO 639-1 code or nullptr for automatic
   detection; Parakeet detects the language itself. Returns false on failure. */
bool transcribe(Model * model, const float * samples, int n_samples, const char * language, std::string & text);

void release(Model * model);

}
