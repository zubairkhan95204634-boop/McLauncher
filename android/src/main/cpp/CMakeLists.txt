cmake_minimum_required(VERSION 3.22.1)
project(mcl_jvm C)

add_library(mcl_jvm SHARED jvm_launcher.c)
target_link_libraries(mcl_jvm PRIVATE log dl)
