cmake_minimum_required(VERSION 3.22.1)
project("assistant_llm" VERSION 1.0.0 LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if (EXISTS ${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libllama.so)
    add_library(ggml-base SHARED IMPORTED)
    set_target_properties(ggml-base PROPERTIES IMPORTED_LOCATION
        ${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libggml-base.so)

    add_library(ggml-cpu SHARED IMPORTED)
    set_target_properties(ggml-cpu PROPERTIES IMPORTED_LOCATION
        ${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libggml-cpu.so)

    add_library(ggml SHARED IMPORTED)
    set_target_properties(ggml PROPERTIES IMPORTED_LOCATION
        ${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libggml.so)

    add_library(llama SHARED IMPORTED)
    set_target_properties(llama PROPERTIES IMPORTED_LOCATION
        ${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libllama.so)

    add_library(llama-common SHARED IMPORTED)
    set_target_properties(llama-common PROPERTIES IMPORTED_LOCATION
        ${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libllama-common.so)

    add_library(assistant_llm SHARED
        llama_jni.cpp
    )

    target_include_directories(assistant_llm PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}/include
        ${CMAKE_CURRENT_SOURCE_DIR}/include/common
    )

    target_link_libraries(assistant_llm
        llama-common
        llama
        ggml
        ggml-cpu
        ggml-base
        android
        log
    )
else()
    add_library(assistant_llm SHARED
        llama_stub.cpp
    )
    target_link_libraries(assistant_llm
        android
        log
    )
endif()
