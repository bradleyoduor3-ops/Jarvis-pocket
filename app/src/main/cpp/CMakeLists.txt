cmake_minimum_required(VERSION 3.22.1)
project(jarvis_native LANGUAGES CXX)

include(FetchContent)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
FetchContent_Declare(
    llama
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG v1.2.0
    GIT_SHALLOW TRUE
    GIT_SUBMODULES_RECURSE TRUE
)
FetchContent_MakeAvailable(llama)

add_library(jarvis_native SHARED native_bridge.cpp)
target_compile_options(jarvis_native PRIVATE $<$<CONFIG:Release>:-O3>)
find_library(log-lib log)
target_link_libraries(jarvis_native PRIVATE llama ${log-lib})
