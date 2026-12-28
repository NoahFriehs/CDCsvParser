# The C++ core as a shared library for the desktop app, JNI entry included.
# The sources are the Android app's core copy.
cmake_minimum_required(VERSION 3.22.1)
project(cdcsvparser CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
# Only the JNI entries leave the library: the JVM's process has other C++ code.
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN ON)

find_package(JNI REQUIRED COMPONENTS JVM)

set(CORE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../app/src/main/cpp)
file(GLOB_RECURSE CORE_SOURCES CONFIGURE_DEPENDS ${CORE_DIR}/*.cpp)

add_library(cdcsvparser SHARED ${CORE_SOURCES})
target_include_directories(cdcsvparser PRIVATE ${CORE_DIR} ${JNI_INCLUDE_DIRS})
if (UNIX AND NOT APPLE)
    # The user's system may carry an older libstdc++ than the build machine. Ours stays inside: exported, its
    # symbols replaced those of Skia in the same process, which then crashed.
    target_link_options(cdcsvparser PRIVATE -static-libstdc++ -static-libgcc -Wl,--no-undefined
            -Wl,--version-script=${CMAKE_CURRENT_SOURCE_DIR}/exports.map)
endif ()
