# Native build of the language-model library: llama.cpp linked statically into one shared
# library, libllm_jni.so, that exports nothing but its JNI functions.
#
# Hard requirement of this project: no network code. Only the core library is built —
# no "common" (which holds the download code), no server, no tools, no OpenSSL/curl.

cmake_minimum_required(VERSION 3.22.1)
project(dictatedroid_llm C CXX)

set(LLAMA_ROOT ${CMAKE_CURRENT_SOURCE_DIR}/../../../../external/llama.cpp)

set(BUILD_SHARED_LIBS      OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS      OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES   OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS      OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP        OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_UI         OFF CACHE BOOL "" FORCE)
set(LLAMA_USE_PREBUILT_UI  OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL          OFF CACHE BOOL "" FORCE)
set(LLAMA_TOOLS_INSTALL    OFF CACHE BOOL "" FORCE)
set(LLAMA_TESTS_INSTALL    OFF CACHE BOOL "" FORCE)

# CPU only. No OpenMP (plain threads: one runtime less in the APK), no KleidiAI (its
# sources would be downloaded at configure time), no GPU backends.
set(GGML_OPENMP            OFF CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI      OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE            OFF CACHE BOOL "" FORCE)

if(ANDROID_ABI STREQUAL "arm64-v8a")
    # Quantized models live on the dot-product instructions. Every phone this app targets has
    # them (ARMv8.2, about 2018 onwards). LlmNative.isSupportedCpu() checks the CPU before the
    # library is loaded, so an older phone gets "not supported" instead of a crash.
    set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
elseif(ANDROID_ABI STREQUAL "x86_64")
    # x86_64 is the emulator. Stay within what the Android x86_64 ABI guarantees (SSE4.2).
    set(GGML_AVX   OFF CACHE BOOL "" FORCE)
    set(GGML_AVX2  OFF CACHE BOOL "" FORCE)
    set(GGML_FMA   OFF CACHE BOOL "" FORCE)
    set(GGML_F16C  OFF CACHE BOOL "" FORCE)
    set(GGML_BMI2  OFF CACHE BOOL "" FORCE)
endif()

# Hidden symbols: whisper.cpp ships its own, different ggml in the same process.
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_C_VISIBILITY_PRESET       hidden)
set(CMAKE_CXX_VISIBILITY_PRESET     hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN ON)

add_subdirectory(${LLAMA_ROOT} ${CMAKE_CURRENT_BINARY_DIR}/llama.cpp EXCLUDE_FROM_ALL)

add_library(llm_jni SHARED llm_jni.cpp llm_core.cpp)
target_compile_features(llm_jni PRIVATE cxx_std_17)
find_library(log-lib log)
target_link_libraries(llm_jni PRIVATE llama ${log-lib})
# Keep every symbol of the static libraries private; only JNIEXPORT functions stay visible.
target_link_options(llm_jni PRIVATE -Wl,--exclude-libs,ALL -Wl,--gc-sections)
