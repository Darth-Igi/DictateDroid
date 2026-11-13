# Native build entry for DictateDroid.
#
# Builds the vendored whisper.cpp as shared libraries (libwhisper.so + the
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

add_subdirectory(${WHISPER_ROOT} ${CMAKE_CURRENT_BINARY_DIR}/whisper.cpp)

# The JNI bridge — linking whisper provides the whisper.h/ggml.h include
# directories transitively (whisper exports them PUBLIC and links ggml PUBLIC).
add_library(whisper_jni SHARED whisper_jni.cpp)
find_library(log-lib log)
target_link_libraries(whisper_jni whisper ${log-lib})
