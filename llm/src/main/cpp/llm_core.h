/*
 * llm_core.h
 * The language-model logic of DictateDroid on top of llama.cpp: load, format, generate.
 * No JNI and no Android in here, so exactly this code also runs in the host test
 * (llm/src/hosttest) with a real model on the build machine and in CI.
 *
 * This file is part of DictateDroid
 * Licensed under the MIT-License
 */

#pragma once

#include <string>
#include <vector>

namespace llm {

/* 0 = error, 1 = warning; anything else is not reported */
typedef void (*LogFunction)(int level, const char * text);

struct Stats {
    /* all tokens of the request; reused_tokens of them were still in the context from the request before */
    long prompt_tokens = 0;
    long reused_tokens = 0;
    long generated_tokens = 0;
    long prompt_ms = 0;
    long generation_ms = 0;
    /* true when the model ended its answer itself; false when it ran into the token limit */
    bool ended = false;
};

struct Session;

/* Once per process, before anything else */
void init(LogFunction log);

/* Loads a GGUF model from an open file descriptor (takes ownership of it) or from a path. nullptr on failure.
   use_mmap = false reads the whole file into memory instead of mapping it (needs that much free memory).
   use_repack = false keeps the weights in the layout of the file instead of llama.cpp's CPU-specific one.
   Both exist for diagnosis; normal use leaves them on. */
Session * load_fd(int fd, int context_tokens, int threads, bool use_mmap = true, bool use_repack = true);
Session * load_path(const char * path, int context_tokens, int threads, bool use_mmap = true, bool use_repack = true);

/* The request in the model's own chat format, as generate() feeds it to the model */
bool format_prompt(const Session * session, const std::string & system, const std::string & user, std::string & prompt);

/* The token ids of a formatted prompt */
bool tokenize(const Session * session, const std::string & prompt, std::vector<int> & tokens);

/* Generates the answer to (system, user), both UTF-8. false on failure or cancellation. */
bool generate(Session * session, const std::string & system, const std::string & user, int max_tokens, float temperature, std::string & answer);

const Stats & stats(const Session * session);

/* Writes the read instruction to a file, so a later session of the same model can skip reading
   it again. Only allowed right after generate(session, system, frame, 0, …) ("prepare"), where
   frame is the user message of an empty dictation: the context must hold exactly that request
   and nothing else (no answer, no other text) — otherwise nothing is written and false comes back.
   The caller passes the frame of an empty dictation, never a real one. */
bool save_prefix(Session * session, const std::string & system, const std::string & frame, const char * path);

/* Loads what save_prefix wrote into a fresh session of the same model. The next generate() then
   reuses it like an instruction read by itself. false (and an empty context) when the file is
   missing, damaged or from another model. */
bool restore_prefix(Session * session, const char * path);

/* Sets how the session computes from now on:
   threads  – number of threads;
   pooled   – keep the worker threads between calls instead of starting them for every token;
   cpus     – bind the threads to these CPU numbers (implies pooled); empty = wherever the system puts them.
   Returns false when the binding was asked for but refused by the system (the session then runs unbound). */
bool configure(Session * session, int threads, bool pooled, const std::vector<int> & cpus);

/* Asks a running generation to stop. Safe to call from any thread. */
void cancel(Session * session);

void release(Session * session);

}  // namespace llm
