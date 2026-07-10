# Native build entry for Voxscribe.
#
# P6.1 only vendors whisper.cpp and builds it as shared libraries so
# libwhisper.so (+ the ggml libs) are produced and packaged into the APK.
# The JNI bridge (whisper_jni.cpp) is added in P6.2.

cmake_minimum_required(VERSION 3.22.1)
project(voxscribe)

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
