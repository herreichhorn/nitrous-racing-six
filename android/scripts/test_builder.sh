#!/usr/bin/env bash
# Makes the game on this computer the way the app does on the device, from the
# build in work/build/android and with the NDK's compiler, and compares the result
# with the library built from the same sources by CMake.
#   android/scripts/test_builder.sh [stop after ms]
. "$(dirname "$0")/common.sh"
NDK=${ANDROID_NDK_HOME:-${ANDROID_HOME:-$(brew --prefix)/share/android-commandlinetools}/ndk/29.0.14206865}
TC=$NDK/toolchains/llvm/prebuilt/$HOST
OUT=$WORK/build/builder-test
rm -rf "$OUT"
mkdir -p "$OUT/classes"
# The app's kit has the headers of the device's compiler; this one those of the NDK's, which runs here.
python3 "$ROOT/android/scripts/make_kit.py" "$WORK/build/android" "$OUT/kit"
(cd "$OUT/kit" && zip -q -r -X "$OUT/kit.zip" .)
javac --release 17 -encoding UTF-8 -d "$OUT/classes" \
    "$ROOT/android/app/src/main/java/com/rr6/recomp/GameBuilder.java" "$ROOT/android/tests/GameBuilderTest.java"
REXGLUE=$(find "$SDK/out" "$WORK/build/host" -type f -name rexglue -not -path "*/android-arm64/*" | head -1)
mkdir "$OUT/libs"  # what lies side by side in the app
cp "$SDK"/out/android-arm64/*.so "$TC/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so" "$OUT/libs"
java -cp "$OUT/classes" com.rr6.recomp.GameBuilderTest "$REXGLUE" "$TC/bin/clang" "$TC/bin/lld" \
    "$OUT/libs" "$OUT/kit.zip" "$GAME/default.xex" "$OUT" "$@" | tail -4
cat "$OUT/logs/build.log" | tail -8
[ $# -eq 0 ] || exit 0
for library in "$OUT/program/libmain.so" "$WORK/build/android/libmain.so"; do
    "$TC/bin/llvm-nm" -D --defined-only "$library" | cut -d' ' -f2- | sort > "$OUT/symbols"
    "$TC/bin/llvm-objdump" -h "$library" | awk '$2 ~ /^\.(text|rodata|data|bss|plt)$/ {printf "%s %s  ", $2, $3}'
    echo "$(wc -l < "$OUT/symbols") exported"
done
