cmake_minimum_required(VERSION 3.21)
project(winampbolsillo LANGUAGES C CXX)

# libprojectM (la reimplementación libre de MilkDrop) como biblioteca compartida propia
# (libprojectM-4.so): así cumple la LGPL, porque se puede reemplazar sin tocar el resto de la app.
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
set(ENABLE_DEBUG_POSTFIX OFF CACHE BOOL "" FORCE)
set(ENABLE_PLAYLIST OFF CACHE BOOL "" FORCE)
set(ENABLE_SYSTEM_PROJECTM_EVAL OFF CACHE BOOL "" FORCE)
set(ENABLE_SYSTEM_GLM OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(BUILD_DOCS OFF CACHE BOOL "" FORCE)
set(ENABLE_SDL_UI OFF CACHE BOOL "" FORCE)
add_subdirectory(projectm)

add_library(pmbridge SHARED pm_jni.cpp)
target_link_libraries(pmbridge PRIVATE libprojectM::projectM GLESv3 EGL log android)
