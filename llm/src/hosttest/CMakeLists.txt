# Host test of the language-model core: builds llm_core.cpp, the very file the app uses,
# against the same pinned llama.cpp and runs it with a real model on the build machine.
# Not part of the Android build.
#
#   cmake -S llm/src/hosttest -B build/hosttest -DCMAKE_BUILD_TYPE=Release
#   cmake --build build/hosttest -j
#   build/hosttest/llm_host <model.gguf> path|fd <system.txt> <user.txt> [max_tokens] [temperature]

cmake_minimum_required(VERSION 3.22)
project(dictatedroid_llm_hosttest C CXX)

set(LLAMA_ROOT ${CMAKE_CURRENT_SOURCE_DIR}/../../../external/llama.cpp)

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
# as in the app
set(GGML_OPENMP            OFF CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI      OFF CACHE BOOL "" FORCE)

add_subdirectory(${LLAMA_ROOT} ${CMAKE_CURRENT_BINARY_DIR}/llama.cpp EXCLUDE_FROM_ALL)

add_executable(llm_host llm_host.cpp ../main/cpp/llm_core.cpp)
target_compile_features(llm_host PRIVATE cxx_std_17)
target_include_directories(llm_host PRIVATE ../main/cpp)
target_link_libraries(llm_host PRIVATE llama)
