cmake_minimum_required(VERSION 3.22.1)
project(omnidoc_renderer)

add_library(
    omnidoc_renderer
    SHARED
    renderer.cpp
)

find_library(log-lib log)
target_link_libraries(omnidoc_renderer ${log-lib})
