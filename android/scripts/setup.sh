#!/usr/bin/env bash
# Fetches the projects the app is built from and applies our patches.
#   android/scripts/setup.sh
. "$(dirname "$0")/common.sh"
need git "macOS: xcode-select --install"
need python3 "brew install python"
need patch "macOS: xcode-select --install"

# ReXGlue 0.10.0 with an Android layer: the folder sdk/.
FH2_COMMIT=6f88eeca7782fe8d894462e4f40156485fc9c350

mkdir -p "$WORK"
"$ROOT/tools/get-game-source.sh" "$GAME_SRC"
"$ROOT/tools/get-native-source.sh" "$WORK/native" "$GAME_SRC"

if [ ! -f "$SDK/.rr6-ready" ]; then
    [ ! -e "$SDK" ] || die "$SDK is not complete. Remove it and start again."
    echo "== ReXGlue SDK with the Android layer (large download) =="
    rm -rf "$WORK/fh2"
    git init -q "$WORK/fh2"
    git -C "$WORK/fh2" fetch -q --depth 1 https://github.com/Gabrick75/fh2-recompiled.git "$FH2_COMMIT"
    git -C "$WORK/fh2" checkout -q --detach FETCH_HEAD
    python3 "$WORK/fh2/tools/fetch_thirdparty.py"
    cp -R "$WORK/fh2/sdk" "$SDK"
    for p in "$ROOT"/sdk-patches/*.patch; do
        echo "Patch: $(basename "$p")"
        patch --forward -s -p1 -d "$SDK" < "$p" || die "$(basename "$p") does not apply."
    done
    touch "$SDK/.rr6-ready"
    rm -rf "$WORK/fh2"
fi
echo "Done. Next: android/scripts/codegen.sh /path/to/disc.iso"
