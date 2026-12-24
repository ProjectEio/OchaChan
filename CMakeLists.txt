cmake_minimum_required(VERSION 3.20)
project(ocha LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# Use ccache for every C/C++ target unless explicitly disabled. Keeping this
# in the project configure step also covers direct CMake builds that do not go
# through tools/android_env.py.
if(NOT "$ENV{OCHA_NO_CCACHE}" STREQUAL "1")
    find_program(OCHA_CCACHE_PROGRAM ccache)
    if(OCHA_CCACHE_PROGRAM)
        set(CMAKE_C_COMPILER_LAUNCHER "${OCHA_CCACHE_PROGRAM}" CACHE STRING
            "Compiler launcher for C sources")
        set(CMAKE_CXX_COMPILER_LAUNCHER "${OCHA_CCACHE_PROGRAM}" CACHE STRING
            "Compiler launcher for C++ sources")
    endif()
endif()

if(MSVC)
    add_compile_options(/utf-8)
endif()
if(WIN32)
    add_compile_definitions(_CRT_SECURE_NO_WARNINGS NOMINMAX)
endif()

add_library(ocha_sdk INTERFACE)
target_include_directories(ocha_sdk INTERFACE sdk/include)

if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/native/engine.cpp")
    add_library(ocha SHARED native/engine.cpp native/elf_loader.cpp native/bridge.cpp)
    target_link_libraries(ocha PRIVATE ocha_sdk ${CMAKE_DL_LIBS})
    if(ANDROID)
        target_sources(ocha PRIVATE native/surface_android.cpp)
        target_link_libraries(ocha PRIVATE android)
        set_target_properties(ocha PROPERTIES CXX_VISIBILITY_PRESET hidden VISIBILITY_INLINES_HIDDEN YES)
        target_link_options(ocha PRIVATE -Wl,-z,max-page-size=16384,--exclude-libs,ALL,--gc-sections)
    endif()
endif()

# The SDK and index-only plugins need no code generation. Native readers use
# the same encoding tables as the packaging tool, written only in the build tree.
find_package(Python3 QUIET COMPONENTS Interpreter)
if(NOT Python3_Interpreter_FOUND)
    set(Python3_EXECUTABLE python3)
endif()
add_custom_command(OUTPUT cp932.inc system4_charset.inc
    COMMAND "${Python3_EXECUTABLE}" -B "${CMAKE_CURRENT_SOURCE_DIR}/tools/charsets.py"
            "${CMAKE_CURRENT_BINARY_DIR}"
    DEPENDS tools/charsets.py VERBATIM)
add_custom_target(ocha_charsets DEPENDS cp932.inc system4_charset.inc)

add_library(ocha_shared STATIC plugins/shared/formats.cpp plugins/shared/puff/puff.c)
target_include_directories(ocha_shared PUBLIC plugins/shared)
target_link_libraries(ocha_shared PUBLIC ocha_sdk)
set_target_properties(ocha_shared PROPERTIES C_VISIBILITY_PRESET hidden CXX_VISIBILITY_PRESET hidden)

file(GLOB manifests CONFIGURE_DEPENDS "plugins/*/ocha.ini")
foreach(manifest IN LISTS manifests)
    get_filename_component(folder "${manifest}" DIRECTORY)
    get_filename_component(id "${folder}" NAME)
    # FEX modules need their private generated headers and link targets.
    if(ANDROID AND EXISTS "${folder}/fex/android.cmake")
        file(GLOB_RECURSE inputs CONFIGURE_DEPENDS
            "${folder}/*" "sdk/include/*.h" "plugins/shared/*.h" "plugins/shared/*.hpp")
        set(builder "${CMAKE_CURRENT_SOURCE_DIR}/tools/${id}_fex.py")
        add_custom_command(OUTPUT "${id}.so" "${id}.zip"
            COMMAND "${Python3_EXECUTABLE}" -B "${builder}" -j 4 --output "${CMAKE_CURRENT_BINARY_DIR}"
            DEPENDS ${inputs} "${builder}" tools/pvz_fex.py tools/engine_pack.py tools/android_env.py
                    tools/plugin_manifest.py tools/charsets.py
            VERBATIM)
        add_custom_target(${id} ALL DEPENDS "${id}.so" "${id}.zip")
        continue()
    endif()
    file(GLOB sources CONFIGURE_DEPENDS "${folder}/src/*.cpp" "${folder}/src/*.c")
    add_library(${id} MODULE ${sources})
    set_target_properties(${id} PROPERTIES PREFIX "" C_VISIBILITY_PRESET hidden
                          CXX_VISIBILITY_PRESET hidden VISIBILITY_INLINES_HIDDEN YES)
    target_link_libraries(${id} PRIVATE ocha_shared)
    target_include_directories(${id} PRIVATE "${folder}/include" "${CMAKE_CURRENT_BINARY_DIR}"
                               third_party/vorbis third_party/lzma)
    if(EXISTS "${folder}/src/script.hpp" OR EXISTS "${folder}/src/player.hpp"
       OR EXISTS "${folder}/include/script.hpp" OR EXISTS "${folder}/src/web.hpp")
        add_dependencies(${id} ocha_charsets)
    endif()
    if(ANDROID)
        target_link_options(${id} PRIVATE -Wl,-z,max-page-size=16384,--exclude-libs,ALL,--gc-sections)
        target_link_libraries(${id} PRIVATE EGL GLESv3 aaudio android jnigraphics)
        if(id STREQUAL "rpgmaker")
            target_link_libraries(${id} PRIVATE dl)
            target_link_options(${id} PRIVATE "-Wl,-z,nodelete")
        endif()
    endif()
endforeach()
