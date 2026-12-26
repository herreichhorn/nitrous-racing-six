#!/bin/bash
# Makes "Nitrous Racing Six.app" for the Mac this runs on.
#   mac/build.sh "/path/to/Ridge Racer 6 (USA).iso"
# The disc is needed once, to build and check; nothing of it gets into the app.
# Everything goes to work/mac; the app and its .zip to dist.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
WORK=${RR6_MAC_WORK:-$ROOT/work/mac}
SDK=$WORK/rexglue-sdk
SDK_COMMIT=d1c9df043ca3c5a55afbf347da3ad20e25a516c0
MOLTENVK=701747d61a0484e91c205e081a24ca592ffa12b4  # 1.4.3
[ "$(uname -s)" = Darwin ] || { echo "ERROR: this needs a Mac." >&2; exit 1; }
for tool in git cmake ninja python3; do
    command -v $tool >/dev/null || { echo "ERROR: $tool is missing: brew install cmake ninja python" >&2; exit 1; }
done
mkdir -p "$WORK"
"$ROOT/tools/get-game-source.sh" "$WORK/RidgeRacer6-Recompilation"
if [ ! -f "$SDK/.nitrous-ready" ]; then
    [ ! -e "$SDK" ] || { echo "ERROR: $SDK is not complete. Remove it and start again." >&2; exit 1; }
    echo "== ReXGlue SDK (large download) =="
    git clone -q --branch rr6 https://github.com/Sirhalo23/rexglue-sdk.git "$SDK"
    git -C "$SDK" checkout -q --detach "$SDK_COMMIT"
    git -C "$SDK" submodule update -q --init --recursive
    git -C "$SDK/thirdparty/moltenvk" fetch -q origin "$MOLTENVK"
    git -C "$SDK/thirdparty/moltenvk" checkout -q --detach "$MOLTENVK"
    git -C "$SDK" apply "$ROOT/mac/rexglue-sdk.patch"
    touch "$SDK/.nitrous-ready"
fi
"$ROOT/tools/get-native-source.sh" "$WORK/native" "$WORK/RidgeRacer6-Recompilation"
export RR6_NATIVE_THIRDPARTY=$WORK/native
cd "$WORK/RidgeRacer6-Recompilation"
REXSDK_DIR=$SDK ./build-macos.sh "$@"
REXSDK_DIR=$SDK ./macos/make-package.sh "$ROOT/dist"
