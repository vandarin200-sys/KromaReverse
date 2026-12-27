cmake_minimum_required(VERSION 3.22.1)
project(kroma_native LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

# Small JNI helper for the auto-update system (container/storage checks).
option(KROMA_BUILD_UPDATE_HELPER "Build libkroma_update_jni.so for the auto-update helper" ON)
# Legacy C++20 pixel engine. Disabled by default: the pixel runtime is pure Rust.
option(KROMA_BUILD_LEGACY_CPP "Build legacy libkroma_native.so pixel engine" OFF)

function(kroma_configure_native_target target)
    target_compile_options(${target} PRIVATE
        -O3
        -ffunction-sections
        -fdata-sections
        -fvisibility=hidden
        -Wall
        -Wextra
        -Wno-unused-parameter
    )
    target_link_options(${target} PRIVATE
        -Wl,--gc-sections
        -Wl,-z,max-page-size=16384
    )
    find_library(LOG_LIB log)
    target_link_libraries(${target} PRIVATE ${LOG_LIB})
endfunction()

if(KROMA_BUILD_UPDATE_HELPER)
    add_library(kroma_update_jni SHARED
        update_native.cpp
    )
    kroma_configure_native_target(kroma_update_jni)
endif()

if(KROMA_BUILD_LEGACY_CPP)
    add_library(kroma_native SHARED
        kroma_native.cpp
    )
    kroma_configure_native_target(kroma_native)
endif()
