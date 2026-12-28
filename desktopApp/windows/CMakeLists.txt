# What the Windows package needs besides the jars: the core with the file dialogs as a DLL and the program that starts Java.
# Cross-built on Linux with MinGW; JNI_HOME = an unpacked Windows JDK (its jni_md.h fits Windows' types).
cmake_minimum_required(VERSION 3.22.1)
project(cdcsvparser_windows CXX RC)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
# Nothing of MinGW has to be installed on the PC.
add_link_options(-static)

set(CORE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../app/src/main/cpp)
file(GLOB_RECURSE CORE_SOURCES CONFIGURE_DEPENDS ${CORE_DIR}/*.cpp)
add_library(cdcsvparser SHARED ${CORE_SOURCES} FileDialogs.cpp)
target_link_libraries(cdcsvparser PRIVATE ole32 uuid shell32)
set_target_properties(cdcsvparser PROPERTIES PREFIX "")
target_include_directories(cdcsvparser PRIVATE ${CORE_DIR} ${JNI_HOME}/include ${JNI_HOME}/include/win32)

add_executable(CDCsvParser WIN32 launcher.cpp app.rc)
target_link_options(CDCsvParser PRIVATE -municode)
