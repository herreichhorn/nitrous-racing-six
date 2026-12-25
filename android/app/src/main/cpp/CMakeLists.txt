# Ridge Racer 6 for Android (arm64-v8a).
#
# Builds the ReXGlue runtime, the Xenos GPU plugin, SDL3, the recompiled game
# and Sirhalo23's fixes. The recompiled sources come from android/scripts/codegen.sh,
# run on the computer first. android/scripts/build_apk.sh calls this file.
cmake_minimum_required(VERSION 3.25)
project(rr6_android LANGUAGES C CXX)

get_filename_component(RR6_ROOT "${CMAKE_CURRENT_LIST_DIR}/../../../../.." ABSOLUTE)
set(REXSDK_DIR "${RR6_ROOT}/work/sdk" CACHE PATH "Merged ReXGlue SDK (scripts/setup.sh)")
set(RR6_GAME_DIR "${RR6_ROOT}/work/RidgeRacer6-Recompilation" CACHE PATH
    "Checkout of Sirhalo23/RidgeRacer6-Recompilation with generated/default")
set(RR6_GENERATED "${RR6_GAME_DIR}/generated/default")

foreach(_needed "${REXSDK_DIR}/CMakeLists.txt" "${RR6_GAME_DIR}/src/main.cpp"
                "${RR6_GENERATED}/sources.cmake")
    if(NOT EXISTS "${_needed}")
        message(FATAL_ERROR "Missing ${_needed}. Run setup.sh and codegen.sh first.")
    endif()
endforeach()

set(CMAKE_CXX_STANDARD 23)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# LSE atomics, native thread-local storage, 16 KB pages (Android 15 and later).
string(APPEND CMAKE_C_FLAGS " -march=armv8.2-a -fno-emulated-tls")
string(APPEND CMAKE_CXX_FLAGS " -march=armv8.2-a -fno-emulated-tls")
# No folder of this computer in messages and in the libraries.
foreach(_language C CXX)
    string(APPEND CMAKE_${_language}_FLAGS
           " -ffile-prefix-map=${REXSDK_DIR}=sdk -ffile-prefix-map=${RR6_GAME_DIR}=game"
           " -ffile-prefix-map=${CMAKE_BINARY_DIR}=build -ffile-prefix-map=${RR6_ROOT}=app")
endforeach()
string(APPEND CMAKE_SHARED_LINKER_FLAGS
       " -Wl,-z,max-page-size=16384 -Wl,-Bsymbolic-functions")

set(REXGLUE_USE_VULKAN ON CACHE BOOL "" FORCE)
set(REXGLUE_USE_D3D12 OFF CACHE BOOL "" FORCE)
set(REXGLUE_ENABLE_TRACY OFF CACHE BOOL "" FORCE)
set(REXGLUE_ENABLE_PERF_COUNTERS ON CACHE BOOL "" FORCE)
set(REXGLUE_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(REXGLUE_VERSION_OVERRIDE "0.10.0-rr6-android" CACHE STRING "" FORCE)
set(REXGLUE_ANDROID_CODEGEN ON CACHE BOOL "" FORCE)  # the app translates the game itself
set(SDL_SHARED ON CACHE BOOL "" FORCE)
set(SDL_STATIC OFF CACHE BOOL "" FORCE)
add_subdirectory("${REXSDK_DIR}" rexglue-sdk)

include("${RR6_GENERATED}/sources.cmake")
set(RR6_REGISTRY_SOURCES
    "${RR6_GENERATED}/rr6_recomp_init.cpp"
    "${RR6_GENERATED}/rr6_recomp_register.cpp")
list(REMOVE_ITEM GENERATED_SOURCES ${RR6_REGISTRY_SOURCES})

set(RR6_FLAGS -g0 -fno-strict-aliasing -fno-char8_t -ffp-contract=off)
set(RR6_INCLUDES "${RR6_GAME_DIR}" "${RR6_GAME_DIR}/src" "${RR6_GENERATED}")

add_library(rr6_recompiled OBJECT ${GENERATED_SOURCES})
target_include_directories(rr6_recompiled PRIVATE ${RR6_INCLUDES})
target_link_libraries(rr6_recompiled PRIVATE rex::runtime)
rexglue_apply_target_settings(rr6_recompiled)
target_precompile_headers(rr6_recompiled PRIVATE "${RR6_GENERATED}/rr6_recomp_pch.h")
target_compile_options(rr6_recompiled PRIVATE ${RR6_FLAGS})

# Large tables that only run once: optimising them costs minutes for nothing.
add_library(rr6_registry OBJECT ${RR6_REGISTRY_SOURCES})
target_include_directories(rr6_registry PRIVATE ${RR6_INCLUDES})
target_link_libraries(rr6_registry PRIVATE rex::runtime)
rexglue_apply_target_settings(rr6_registry)
target_compile_options(rr6_registry PRIVATE ${RR6_FLAGS} -O0)

# libmain.so: SDLActivity loads it and calls its exported SDL_main.
file(GLOB RR6_FIX_SOURCES CONFIGURE_DEPENDS "${RR6_GAME_DIR}/src/*.cpp")
# The settings file, shared by the menu and the Mac app.
list(APPEND RR6_FIX_SOURCES "${RR6_GAME_DIR}/macos/settings.cpp")
add_library(main SHARED ${RR6_FIX_SOURCES} "${CMAKE_CURRENT_LIST_DIR}/touch_gamepad_jni.cpp")
target_include_directories(main PRIVATE ${RR6_INCLUDES})
target_link_libraries(main PRIVATE rr6_recompiled rr6_registry rex::runtime)
target_compile_options(main PRIVATE ${RR6_FLAGS})
# rex_app.cpp, compiled into the game, and our sources use
# libraries the runtime links privately.
foreach(_private imgui renderdoc xxhash SDL3::Headers)
    if(TARGET ${_private})
        target_include_directories(main PRIVATE
            $<TARGET_PROPERTY:${_private},INTERFACE_INCLUDE_DIRECTORIES>)
    endif()
endforeach()
rexglue_configure_target(main GPU_PLUGINS xenos)

# The native renderer beside the emulated graphics, for tests on one's own devices only: the game's shaders, translated
# on the computer, become part of the app. build_apk.sh sets the paths, see RidgeRacer6-Recompilation/native/README.md.
option(RR6_NATIVE_GPU "Also build the native renderer. The app then holds parts of the game" OFF)
if(RR6_NATIVE_GPU)
    set(RR6_NATIVE_TARGET main)
    set(RR6_NATIVE_XEX "" CACHE FILEPATH "The game's default.xex")
    include("${RR6_GAME_DIR}/native/native.cmake")
    target_link_libraries(main PRIVATE SDL3::SDL3 rex_android_gpu_driver android log)
endif()
