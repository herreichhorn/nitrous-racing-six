#!/usr/bin/env bash
# Builds clang and lld for Android (arm64), with which the app makes the game on the device.
# Needed once. Takes about 3 GB of space and, on a fast computer, about a quarter of an hour.
#   android/scripts/build_compiler.sh [llvm-project-21.1.8.src.tar.xz]
# Without the archive it is downloaded (159 MB) from LLVM's page on GitHub.
#
# The choice of options follows XDroid360's toolchain/ (udarmolota, MIT).
. "$(dirname "$0")/common.sh"
need cmake "brew install cmake"
need ninja "brew install ninja"
VERSION=21.1.8  # the same main version as the NDK's clang and libc++
SHA256=4633a23617fa31a3ea51242586ea7fb1da7140e426bd62fc164261fe036aa142
NDK=${ANDROID_NDK_HOME:-${ANDROID_HOME:-$(brew --prefix 2>/dev/null || echo /opt/homebrew)/share/android-commandlinetools}/ndk/29.0.14206865}
[ -d "$NDK" ] || die "The NDK is missing: $NDK"
DIR=$WORK/compiler
NAME=llvm-project-$VERSION.src
SRC=$DIR/src/$NAME
ARCHIVE=${1:-$DIR/$NAME.tar.xz}
mkdir -p "$DIR/src" "$DIR/ready"

if [ ! -d "$SRC/llvm" ]; then
    [ -f "$ARCHIVE" ] || curl -fL --retry 3 -o "$ARCHIVE" \
        "https://github.com/llvm/llvm-project/releases/download/llvmorg-$VERSION/$NAME.tar.xz"
    [ "$(sha256 "$ARCHIVE")" = "$SHA256" ] || die "$ARCHIVE is not the expected archive."
    echo "== Unpacking =="
    tar -xJf "$ARCHIVE" -C "$DIR/src" "$NAME/llvm" "$NAME/clang" "$NAME/lld" "$NAME/cmake" \
        "$NAME/third-party" "$NAME/libunwind"
fi

set -- -G Ninja -S "$SRC/llvm" -DCMAKE_BUILD_TYPE=Release -DLLVM_TARGETS_TO_BUILD=AArch64 \
    -DLLVM_INCLUDE_TESTS=OFF -DLLVM_INCLUDE_EXAMPLES=OFF -DLLVM_INCLUDE_BENCHMARKS=OFF \
    -DLLVM_INCLUDE_DOCS=OFF -DCLANG_INCLUDE_TESTS=OFF -DCLANG_INCLUDE_DOCS=OFF \
    -DCLANG_ENABLE_STATIC_ANALYZER=OFF -DLLVM_ENABLE_ZLIB=OFF -DLLVM_ENABLE_ZSTD=OFF \
    -DLLVM_ENABLE_LIBXML2=OFF -DLLVM_ENABLE_LIBEDIT=OFF -DLLVM_ENABLE_BINDINGS=OFF \
    -DLLVM_APPEND_VC_REV=OFF
echo "== Tools for this computer =="
[ -f "$DIR/host/build.ninja" ] || cmake "$@" -B "$DIR/host" -DLLVM_ENABLE_PROJECTS=clang
ninja -C "$DIR/host" -j "$JOBS" llvm-tblgen clang-tblgen

echo "== clang and lld for Android =="
[ -f "$DIR/android/build.ninja" ] || cmake "$@" -B "$DIR/android" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_static \
    -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON \
    -DCMAKE_C_FLAGS_RELEASE="-O2 -DNDEBUG -g0 -ffile-prefix-map=$SRC=llvm-project -ffile-prefix-map=$DIR=compiler" \
    -DCMAKE_CXX_FLAGS_RELEASE="-O2 -DNDEBUG -g0 -ffile-prefix-map=$SRC=llvm-project -ffile-prefix-map=$DIR=compiler" \
    -DCMAKE_EXE_LINKER_FLAGS="-Wl,--icf=safe -Wl,--gc-sections" \
    -DLLVM_ENABLE_PROJECTS="clang;lld" \
    -DLLVM_HOST_TRIPLE=aarch64-linux-android29 -DLLVM_DEFAULT_TARGET_TRIPLE=aarch64-linux-android29 \
    -DLLVM_NATIVE_TOOL_DIR="$DIR/host/bin" -DLLVM_TABLEGEN="$DIR/host/bin/llvm-tblgen" \
    -DCLANG_TABLEGEN="$DIR/host/bin/clang-tblgen" \
    -DLLVM_INCLUDE_UTILS=OFF -DLLVM_BUILD_UTILS=OFF -DLLVM_PARALLEL_LINK_JOBS=2 \
    -DCMAKE_INSTALL_PREFIX=/nowhere
ninja -C "$DIR/android" -j "$JOBS" clang lld

STRIP=$NDK/toolchains/llvm/prebuilt/$HOST/bin/llvm-strip
"$STRIP" --strip-all -o "$DIR/ready/clang" "$DIR/android/bin/clang"
"$STRIP" --strip-all -o "$DIR/ready/lld" "$DIR/android/bin/lld"
rm -rf "$DIR/ready/resources"
mkdir -p "$DIR/ready/resources"
cp -R "$DIR/android/lib/clang/21/include" "$DIR/ready/resources/"
cp "$SRC/llvm/LICENSE.TXT" "$DIR/ready/LICENSE.TXT"
ls -lh "$DIR/ready"
echo "Done. $DIR/src, host and android can be deleted."
