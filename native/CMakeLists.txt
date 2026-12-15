cmake_minimum_required(VERSION 3.22)
project(aichat_local CXX)

# v1.4: backend CPU llama.cpp dibangun sebagai beberapa varian .so
# (armv8.0, armv8.2+dotprod, +fp16, armv8.6+i8mm, armv9+SVE2/SME)
# dan dipilih saat runtime sesuai fitur CPU HP (GGML_BACKEND_DL +
# GGML_CPU_ALL_VARIANTS, sama seperti contoh Android resmi llama.cpp).
# Build lama hanya baseline armv8.0 tanpa dotprod/fp16 sehingga
# prefill Q4_K_M sangat lambat di HP modern. Varian lama tetap ada,
# jadi HP armv8.0 tidak kena SIGILL.
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL ON CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS ON CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_LTO ON CACHE BOOL "" FORCE)

add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../third_party/llama.cpp llama-build)

add_library(aichat_local SHARED local_jni.cpp)
# JNI wrapper sendiri tetap baseline armv8-a (tanpa instruksi khusus);
# komputasi berat ada di varian backend ggml-cpu di atas.
target_compile_options(aichat_local PRIVATE -O3 -march=armv8-a)
target_link_libraries(aichat_local PRIVATE llama android log)
