cmake_minimum_required(VERSION 3.14)
project(tplayer_llm C CXX)

# 相对于本目录：源码 D:/llama.cpp，构建产物 D:/llama.cpp/build-android
get_filename_component(LLAMA_SRC_DIR "${CMAKE_CURRENT_LIST_DIR}/.." ABSOLUTE)
set(LLAMA_BUILD_DIR "${LLAMA_SRC_DIR}/build-android" CACHE PATH "llama.cpp build dir")

find_library(LOG_LIB log)

add_library(tplayer_llm SHARED llama_jni.cpp)
target_include_directories(tplayer_llm PRIVATE "${LLAMA_SRC_DIR}/include" "${LLAMA_SRC_DIR}/ggml/include")

# 链接主构建产出的 libllama.so 与 ggml 后端 .so（均在 build 目录 bin/ 下）
file(GLOB LLAMA_SOS "${LLAMA_BUILD_DIR}/bin/*.so")
target_link_libraries(tplayer_llm PRIVATE
    ${LOG_LIB}
    ${LLAMA_SOS})

set_target_properties(tplayer_llm PROPERTIES LIBRARY_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}/lib")