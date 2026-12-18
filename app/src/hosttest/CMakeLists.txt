# Host test of the speech recognition core: builds asr_core.cpp, the very file the app uses,
# against the same whisper.cpp with the same build options (CPU backend variants loaded at
# run time) and runs it with real models on the build machine. Not part of the Android build.
#
#   cmake -S app/src/hosttest -B build/asr-host -DCMAKE_BUILD_TYPE=Release
#   cmake --build build/asr-host -j
#   build/asr-host/bin/asr_host <model> <audio.wav> [word that must appear …]

cmake_minimum_required(VERSION 3.22)
project(dictatedroid_asr_hosttest C CXX)

set(WHISPER_ROOT ${CMAKE_CURRENT_SOURCE_DIR}/../../../external/whisper.cpp)

# as in app/src/main/cpp/CMakeLists.txt
set(BUILD_SHARED_LIBS      ON  CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE            OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL        ON  CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS  ON  CACHE BOOL "" FORCE)

# executable and backend libraries side by side, as in the app's native library directory
set(CMAKE_RUNTIME_OUTPUT_DIRECTORY ${CMAKE_BINARY_DIR}/bin)
set(CMAKE_LIBRARY_OUTPUT_DIRECTORY ${CMAKE_BINARY_DIR}/bin)

add_subdirectory(${WHISPER_ROOT} ${CMAKE_CURRENT_BINARY_DIR}/whisper.cpp)

add_executable(asr_host asr_host.cpp ../main/cpp/asr_core.cpp)
target_compile_features(asr_host PRIVATE cxx_std_17)
target_include_directories(asr_host PRIVATE ../main/cpp)
target_link_libraries(asr_host PRIVATE whisper parakeet)
set_target_properties(asr_host PROPERTIES BUILD_RPATH "$ORIGIN")
