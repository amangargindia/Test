cmake_minimum_required(VERSION 3.22.1)
project(focuswhisper)

set(CMAKE_CXX_STANDARD 17)
set(W ${CMAKE_CURRENT_SOURCE_DIR}/whisper.cpp)

file(READ "${W}/CMakeLists.txt" MAIN_CMAKE_CONTENT)
string(REGEX MATCH "project\\(\"whisper\\.cpp\" VERSION ([0-9]+\\.[0-9]+\\.[0-9]+)\\)" VERSION_MATCH "${MAIN_CMAKE_CONTENT}")
set(WHISPER_VERSION "${CMAKE_MATCH_1}")

# 64-bit ARM phones from about 2018 on (ARMv8.2) get half-precision and dot-product maths, which makes
# Whisper several times faster. The app checks the processor before loading the library.
if (${ANDROID_ABI} STREQUAL "arm64-v8a")
    set(ARCH_FLAGS -march=armv8.2-a+fp16+dotprod)
endif ()
add_compile_options(${ARCH_FLAGS})
if (NOT ${CMAKE_BUILD_TYPE} STREQUAL "Debug")
    add_compile_options(-O3 -ffunction-sections -fdata-sections)
endif ()

# Only the CPU backend; the other backends are not in the vendored copy.
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
add_subdirectory(${W}/ggml ggml)

find_library(LOG_LIB log)
add_library(focuswhisper SHARED ${W}/src/whisper.cpp ${W}/src/aneforge/whisper-aneforge.cpp focus_whisper.cpp)
target_compile_definitions(focuswhisper PRIVATE WHISPER_VERSION="${WHISPER_VERSION}" GGML_USE_CPU)
target_include_directories(focuswhisper PRIVATE ${W} ${W}/src ${W}/include ${W}/ggml/include)
target_compile_options(focuswhisper PRIVATE -fvisibility=hidden -fvisibility-inlines-hidden)
target_link_options(focuswhisper PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL)
target_link_libraries(focuswhisper ${LOG_LIB} android ggml)
