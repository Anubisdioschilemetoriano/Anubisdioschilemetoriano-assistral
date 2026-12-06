cmake_minimum_required(VERSION 3.22.1)
project(assistral_llm)

# llama.cpp se descarga y compila en el build (GitHub Actions / NDK).
include(FetchContent)
FetchContent_Declare(
  llama_cpp
  GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
  GIT_TAG b4614
)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
FetchContent_MakeAvailable(llama_cpp)

add_library(assistral_llm SHARED llamacpp_jni.cpp)
target_link_libraries(assistral_llm PRIVATE llama)
target_compile_options(assistral_llm PRIVATE -O3 -fexceptions -frtti)
