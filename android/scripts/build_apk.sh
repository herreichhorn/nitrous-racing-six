#!/usr/bin/env bash
# Builds the APK and, if asked to, installs it by USB. It holds nothing of the game: the app
# makes the game's program on the device, from the player's disc (GameBuilder.java).
#   android/scripts/build_apk.sh [install]
#
# RR6_NATIVE_GPU=1 also builds the native renderer (a test). THAT APK HOLDS THE GAME'S SHADERS, translated on this
# computer: it is for your own devices, never to be passed on. It is made apart from the normal one, as
# work/build/apk-private/nitrous-racing-six-PRIVATE.apk. Needs macOS, the sources (RR6_NATIVE_SOURCE, a checkout of
# github.com/stuken/rr6 with its submodules) and XenosRecomp (native/build.sh in RidgeRacer6-Recompilation makes it).
. "$(dirname "$0")/common.sh"
need cmake "brew install cmake"
need ninja "brew install ninja"
javac -version >/dev/null 2>&1 || die "Java 17 or later is missing: brew install --cask temurin@17"
need zip ""

if [ -z "${ANDROID_HOME:-}" ]; then
    BREW=$(brew --prefix 2>/dev/null || echo /opt/homebrew)
    for d in "$HOME/Library/Android/sdk" "$HOME/Android/Sdk" "$BREW/share/android-commandlinetools"; do
        if [ -d "$d" ]; then ANDROID_HOME=$d; break; fi
    done
fi
[ -n "${ANDROID_HOME:-}" ] || die "No Android SDK found. Set ANDROID_HOME."
NDK=${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/29.0.14206865}
BT=${ANDROID_BUILD_TOOLS:-$ANDROID_HOME/build-tools/36.0.0}
JAR=${ANDROID_JAR:-$ANDROID_HOME/platforms/android-36/android.jar}
APP=$ROOT/android/app/src/main
OUT=$WORK/build/apk
NATIVE=$WORK/build/android
APK=$OUT/nitrous-racing-six.apk
KIT=$WORK/build/kit
NATIVE_GPU=(-DRR6_NATIVE_GPU=OFF)
SHADERS=()
if [ "${RR6_NATIVE_GPU:-0}" = 1 ]; then
    OUT=$WORK/build/apk-private
    NATIVE=$WORK/build/android-private
    APK=$OUT/nitrous-racing-six-PRIVATE.apk
    KIT=$WORK/build/kit-private
    SOURCE=${RR6_NATIVE_SOURCE:-$ROOT/../nativer-renderer/quelle/rr6}
    XENOSRECOMP=${RR6_XENOSRECOMP:-$ROOT/../RidgeRacer6-Recompilation/out/build/xenosrecomp/XenosRecomp/XenosRecomp}
    [ -x "$XENOSRECOMP" ] || die "$XENOSRECOMP is missing."
    grep -q resolveAttachments "$SOURCE/thirdparty/plume/plume_render_interface_types.h" ||
        die "$SOURCE/thirdparty/plume is missing or without native/patches/plume.patch."
    NATIVE_GPU=(-DRR6_NATIVE_GPU=ON -DRR6_NATIVE_THIRDPARTY="$SOURCE/thirdparty" -DRR6_XENOSRECOMP="$XENOSRECOMP"
                -DRR6_NATIVE_XEX="$GAME/default.xex")
    SHADERS=(--with-shaders)
fi

for f in "$NDK/build/cmake/android.toolchain.cmake" "$JAR" "$BT/aapt2" "$BT/d8" "$BT/zipalign" \
         "$BT/apksigner"; do
    [ -e "$f" ] || die "$f is missing. See BUILDING.md."
done
[ -f "$GAME_SRC/generated/default/sources.cmake" ] || die "Run android/scripts/codegen.sh first."
COMPILER=$WORK/compiler/ready
[ -x "$COMPILER/llvm" ] || die "Run android/scripts/build_compiler.sh first."

echo "== Native libraries =="
cmake -S "$APP/cpp" -B "$NATIVE" -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_shared \
    -DCMAKE_BUILD_TYPE=Release \
    -DREXSDK_DIR="$SDK" -DRR6_GAME_DIR="$GAME_SRC" "${NATIVE_GPU[@]}"
cmake --build "$NATIVE" --parallel "$JOBS" --target main rexglue rexgpu-xenos rex_android_gpu_driver \
    main_hook hook_impl file_redirect_hook gsl_alloc_hook

rm -rf "$OUT"
LIBS=$OUT/stage/lib/arm64-v8a
mkdir -p "$LIBS" "$OUT/classes" "$OUT/dex" "$OUT/gen" "$OUT/assets/sounds"
TC=$NDK/toolchains/llvm/prebuilt/$HOST
for name in librexruntime.so librexgpu-xenos.so libSDL3.so librex_android_gpu_driver.so \
            libmain_hook.so libhook_impl.so libfile_redirect_hook.so libgsl_alloc_hook.so; do
    src=$(find "$NATIVE" "$SDK/out/android-arm64" -type f -name "$name" 2>/dev/null | head -1)
    [ -n "$src" ] || die "$name was not built."
    "$TC/bin/llvm-strip" --strip-unneeded -o "$LIBS/$name" "$src"
done
"$TC/bin/llvm-strip" --strip-unneeded -o "$LIBS/libc++_shared.so" \
    "$TC/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so"
# Programs, but Android only installs (and runs) files with such names.
"$TC/bin/llvm-strip" --strip-all -o "$LIBS/librexglue_tool.so" "$SDK/out/android-arm64/rexglue"
cp "$COMPILER/llvm" "$LIBS/libllvm_tool.so"

echo "== Kit =="
python3 "$ROOT/android/scripts/make_kit.py" ${SHADERS[@]+"${SHADERS[@]}"} "$NATIVE" "$KIT" "$COMPILER/resources"
(cd "$KIT" && zip -q -r -X -9 "$OUT/assets/kit.zip" .)
cp "$KIT/ID" "$OUT/assets/kit.id"
python3 "$ROOT/android/scripts/collect_licenses.py" "$OUT/assets/licenses" "$NDK"

echo "== App =="
cp "$ROOT/config/rr6_recomp.toml" "$GAME_SRC/gamecontrollerdb.txt" "$OUT/assets/"
cp "$GAME_SRC/assets/achievement.wav" "$OUT/assets/sounds/"
"$BT/aapt2" compile --dir "$APP/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" --manifest "$APP/AndroidManifest.xml" -I "$JAR" \
    -A "$OUT/assets" --min-sdk-version 29 --target-sdk-version 36 --java "$OUT/gen" "$OUT/res.zip"
find "$SDK/thirdparty/sdl3/android-project/app/src/main/java" "$APP/java" "$OUT/gen" -name '*.java' \
    > "$OUT/sources.txt"
javac --release 17 -nowarn -encoding UTF-8 -classpath "$JAR" -d "$OUT/classes" @"$OUT/sources.txt"
(cd "$OUT/classes" && zip -q -r "$OUT/classes.jar" .)
"$BT/d8" --release --min-api 29 --lib "$JAR" --output "$OUT/dex" "$OUT/classes.jar"
cp "$OUT/dex/classes.dex" "$OUT/stage/"
(cd "$OUT/stage" && zip -q -X -9 "$OUT/base.apk" classes.dex && zip -q -X -9 -r "$OUT/base.apk" lib)
# SMALLEST=1 packs it more tightly: some 3% less, for a few minutes more.
"$BT/zipalign" -f ${SMALLEST:+-z} -P 16 4 "$OUT/base.apk" "$OUT/aligned.apk"

# A test key of your own (for a release see sign_release.sh), kept outside build/: Android only updates an app
# (and keeps its saves) when the key stays the same.
KEY=$WORK/debug.keystore
[ -f "$KEY" ] || keytool -genkeypair -keystore "$KEY" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
"$BT/apksigner" sign --ks "$KEY" --ks-pass pass:android --key-pass pass:android --out "$APK" \
    "$OUT/aligned.apk"
rm -f "$OUT/base.apk" "$OUT/aligned.apk"
python3 "$ROOT/android/scripts/check_apk.py" ${SHADERS[@]+"${SHADERS[@]}"} "$APK" "$NATIVE" "$GAME"
ls -lh "$APK"

if [ "${1:-}" = install ]; then
    ADB=$(command -v adb || echo "$ANDROID_HOME/platform-tools/adb")
    "$ADB" install -r "$APK"
fi
