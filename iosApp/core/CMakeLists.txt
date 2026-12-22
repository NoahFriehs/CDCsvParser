# The C++ core as a static library for the iOS app. The sources are the
# Android app's core copy; only its JNI entry stays out.
cmake_minimum_required(VERSION 3.22.1)
project(nfcore CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

set(CORE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../app/src/main/cpp)
file(GLOB_RECURSE CORE_SOURCES CONFIGURE_DEPENDS ${CORE_DIR}/*.cpp)
list(FILTER CORE_SOURCES EXCLUDE REGEX "/JniBridge\\.cpp$")

add_library(nfcore STATIC ${CORE_SOURCES})
target_include_directories(nfcore PUBLIC ${CORE_DIR} PRIVATE ${CORE_DIR}/XML)
