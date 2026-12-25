#!/usr/bin/env bash
# The recompilation project with our changes, for Android and the Mac alike.
#   tools/get-game-source.sh <folder>
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
COMMIT=50d1c9d3268eff1ada34a413b026697a02331e0a
DEST=$1
if [ -f "$DEST/src/pause_menu.cpp" ]; then exit 0; fi
[ ! -e "$DEST" ] || { echo "ERROR: $DEST is not complete. Remove it and start again." >&2; exit 1; }
echo "== RidgeRacer6-Recompilation =="
git clone -q https://github.com/Sirhalo23/RidgeRacer6-Recompilation.git "$DEST"
git -C "$DEST" checkout -q -b nitrous "$COMMIT"
for p in "$ROOT"/game-patches/*.patch; do
    echo "Patch: $(basename "$p")"
    git -C "$DEST" apply --index "$p"
done
# As a whole file: a patch would show what it takes out, and that is translated game code.
cp "$ROOT/game-patches/dispatch_fixes.cpp" "$DEST/src/"
git -C "$DEST" add src/dispatch_fixes.cpp
git -C "$DEST" -c user.name=nitrous -c user.email=nitrous@localhost commit -q -m "Nitrous Racing Six"
