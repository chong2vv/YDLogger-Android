cmake_minimum_required(VERSION 3.22.1)
project("ydlogger")

add_library(ydlogger SHARED
    src/main/cpp/yd_logger_jni.cpp
    src/main/cpp/yd-mmap-core/src/YDMmapLogger.cpp
)

target_include_directories(ydlogger PRIVATE
    src/main/cpp/yd-mmap-core/src
)

find_library(log-lib log)

target_link_libraries(ydlogger ${log-lib})
