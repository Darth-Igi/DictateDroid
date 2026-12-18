# Native build entry for DictateDroid.
#
# Builds the vendored whisper.cpp as shared libraries (libwhisper.so, libparakeet.so + the
# ggml libs) plus libwhisper_jni.so, the thin JNI bridge behind WhisperBridge.kt.

cmake_minimum_required(VERSION 3.22.1)
project(dictatedroid)

# Vendored whisper.cpp lives at the repo root under external/whisper.cpp.
# From app/src/main/cpp that is four directories up.
set(WHISPER_ROOT ${CMAKE_CURRENT_SOURCE_DIR}/../../../../external/whisper.cpp)

# Build whisper.cpp as shared libraries (libwhisper.so + ggml libs) so they
# land in the APK; trim everything we do not ship.
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)

# One CPU backend per instruction-set level (ARMv8.0 base, ARMv8.2 with dot product and
# fp16, ARMv8.6 with Int8 matrix instructions, ARMv9 …), loaded at run time: asr_core.cpp
# takes the best one without SVE that the phone's processor supports (the ARMv9 variants are
# not packaged, see app/build.gradle.kts). Up to 0.3.0 only the ARMv8.0 base was built:
# Parakeet three times, Whisper a third slower (docs/spracherkennung/messung.md); a single
# fixed newer level would shut out older phones. The libraries must exist as files: app/build.gradle.kts sets
# useLegacyPackaging. GGML_NATIVE stays off (cross build).
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL ON CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS ON CACHE BOOL "" FORCE)

add_subdirectory(${WHISPER_ROOT} ${CMAKE_CURRENT_BINARY_DIR}/whisper.cpp)

# The JNI bridge — linking whisper provides the whisper.h/ggml.h include
# directories transitively (whisper exports them PUBLIC and links ggml PUBLIC).
add_library(whisper_jni SHARED whisper_jni.cpp asr_core.cpp)
find_library(log-lib log)
target_link_libraries(whisper_jni whisper parakeet ${log-lib})
