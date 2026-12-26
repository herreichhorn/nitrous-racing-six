#!/usr/bin/env bash
# Packs the source of the apps: this repository and the projects as patched.
#   tools/source-archive.sh [<RidgeRacer6-Recompilation> <rexglue-sdk of the Mac> <Android SDK> <plume and XenosRecomp>]
# Without folders, those that setup.sh and mac/build.sh made. Only files known to
# git go in, so nothing made from the game does.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
GAME_SRC=${1:-$ROOT/work/RidgeRacer6-Recompilation}
MAC_SDK=${2:-$ROOT/work/mac/rexglue-sdk}
ANDROID_SDK=${3:-$ROOT/work/sdk}
NATIVE=${4:-$ROOT/work/native}
VERSION=$(sed -n 's/.*versionName="\([^"]*\)".*/\1/p' "$ROOT/android/app/src/main/AndroidManifest.xml")
NAME=NitrousRacingSix-$VERSION-source
STAGE=$(mktemp -d)
trap 'rm -rf "$STAGE"' EXIT

add() {  # <folder> <name in the archive> [<what to leave out>]
    [ -e "$1/.git" ] || [ "$1" = "$ANDROID_SDK" ] || { echo "ERROR: $1 is missing." >&2; exit 1; }
    echo "$2"
    mkdir -p "$STAGE/$NAME/$2"
    if [ -e "$1/.git" ]; then
        (cd "$1" && git ls-files -z --recurse-submodules -- . ${3:+":!$3"})
    else  # setup.sh leaves the Android SDK without a repository
        (cd "$1" && find . -type f -not -path "./out/*" -not -name .rr6-ready -print0)
    fi | (cd "$1" && tar --null -T - -cf -) | tar -xf - -C "$STAGE/$NAME/$2"
}
add "$ROOT" nitrous-racing-six
add "$GAME_SRC" RidgeRacer6-Recompilation
add "$MAC_SDK" rexglue-sdk-mac
add "$ANDROID_SDK" rexglue-sdk-android
add "$NATIVE/plume" native-renderer/plume
add "$NATIVE/XenosRecomp" native-renderer/XenosRecomp thirdparty  # DXC, a tool that builds the renderer's shaders, and unused
if find "$STAGE" -type f \( -iname '*.xex' -o -iname '*.iso' -o -name 'rr6_recomp_*.cpp' -o -path '*/generated/default/*' \
        -o -path "$STAGE/$NAME/RidgeRacer6-Recompilation/*.dat" \) | grep . >&2; then
    echo "ERROR: these do not belong into the archive." >&2
    exit 1
fi
mkdir -p "$ROOT/dist"
# Without the name of whoever packs it, and without the attributes macOS gives to files.
OWNER=(--owner=0 --group=0 --numeric-owner)
if tar --version | grep -q bsdtar; then
    OWNER=(--uid 0 --gid 0 --uname root --gname root --no-xattrs --no-mac-metadata)
fi
COPYFILE_DISABLE=1 tar "${OWNER[@]}" -cf - -C "$STAGE" "$NAME" | xz -T0 -6 > "$ROOT/dist/$NAME.tar.xz"
ls -lh "$ROOT/dist/$NAME.tar.xz"
