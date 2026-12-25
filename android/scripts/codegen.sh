#!/usr/bin/env bash
# Translates your disc's default.xex to C++ (only on this computer: pass nothing of it on).
#   android/scripts/codegen.sh /path/to/disc.iso
#   android/scripts/codegen.sh /path/to/the/extracted/folder
#   android/scripts/codegen.sh            (when work/game is there already)
. "$(dirname "$0")/common.sh"
need cmake "brew install cmake"
need ninja "brew install ninja"
need python3 "brew install python"
[ -f "$SDK/.rr6-ready" ] || die "Run android/scripts/setup.sh first."

if [ $# -ge 1 ]; then
    if [ -d "$1" ]; then
        [ -f "$1/default.xex" ] || die "There is no default.xex in $1."
        [ "$(sha256 "$1/default.xex")" = "$XEX_SHA256" ] ||
            die "The default.xex in $1 is not the supported USA version."
        if [ -L "$GAME" ]; then rm -f "$GAME"; fi
        [ ! -e "$GAME" ] || die "$GAME exists already. Start without a path, or remove that folder."
        ln -s "$(cd "$1" && pwd)" "$GAME"
    elif [ -f "$1" ]; then
        [ -f "$GAME/default.xex" ] || python3 "$GAME_SRC/tools/extract_xiso.py" "$1" extract "$GAME"
    else
        die "$1 not found."
    fi
fi
[ -f "$GAME/default.xex" ] || die "No default.xex. Name the .iso or the extracted folder."
[ "$(sha256 "$GAME/default.xex")" = "$XEX_SHA256" ] ||
    die "The default.xex in $GAME is not the supported USA version. Remove that folder and start again."

echo "== Building the translator =="
if [ ! -f "$WORK/build/host/build.ninja" ]; then
    if [ "$(uname -s)" = Darwin ]; then
        # The SDK's own mac preset, without its multi-config generator.
        arch=$(uname -m)
        if [ "$arch" = arm64 ]; then march=-march=armv8-a; else march=-march=x86-64-v3; fi
        set -- -DCMAKE_OSX_ARCHITECTURES="$arch" -DCMAKE_OSX_DEPLOYMENT_TARGET=14.0
    else
        march=-march=x86-64-v2
        set --
    fi
    cmake -S "$SDK" -B "$WORK/build/host" -G Ninja -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_C_COMPILER="${CC:-clang}" -DCMAKE_CXX_COMPILER="${CXX:-clang++}" \
        -DCMAKE_C_FLAGS="$march" -DCMAKE_CXX_FLAGS="$march" \
        -DREXGLUE_USE_VULKAN=ON -DREXGLUE_USE_D3D12=OFF -DREXGLUE_ENABLE_TRACY=OFF \
        -DREXGLUE_BUILD_TESTS=OFF -DREXGLUE_VERSION_OVERRIDE=0.10.0-rr6-android "$@"
fi
cmake --build "$WORK/build/host" --target rexglue --parallel "$JOBS"
REXGLUE=$(find "$SDK/out" "$WORK/build/host" -type f -name rexglue -not -path "*/android-arm64/*" 2>/dev/null | head -1)
[ -n "$REXGLUE" ] || die "The translator was not found."

echo "== Translating =="
cd "$GAME_SRC"
"$REXGLUE" codegen rr6_recomp_manifest.toml
[ -f generated/default/sources.cmake ] || die "No code was generated."
echo "Done. Next: android/scripts/build_compiler.sh (once), then android/scripts/build_apk.sh"
