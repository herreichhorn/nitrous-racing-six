#!/usr/bin/env bash
# For whoever works on the code: writes the patches from the working copies.
#   tools/export-patches.sh <RidgeRacer6-Recompilation> <rexglue-sdk of the Mac> [<Android SDK>]
# The last one is work/sdk as a repository whose first commit is fh2-recompiled's
# sdk/ with the patches 00 to 04.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
clean() { [ -z "$(git -C "$1" status --porcelain --untracked-files=no)" ] || { echo "ERROR: $1 has uncommitted changes." >&2; exit 1; }; }
clean "$1"; clean "$2"
# dispatch_fixes.cpp apart: see get-game-source.sh.
git -C "$1" diff --binary 50d1c9d3268eff1ada34a413b026697a02331e0a HEAD -- . ':!src/dispatch_fixes.cpp' \
    > "$ROOT/game-patches/nitrous-racing-six.patch"
git -C "$1" show HEAD:src/dispatch_fixes.cpp > "$ROOT/game-patches/dispatch_fixes.cpp"
if grep -nE '^-.*(ctx\.(r|f|ctr|lr|cr)[0-9]*\.|REX_(LOAD|STORE)_)' "$ROOT"/game-patches/*.patch | grep -v 'rr6::'; then  # what calls our namespace was written by hand
    echo "ERROR: the patch takes out translated game code, which would then be in it." >&2
    exit 1
fi
git -C "$2" diff --binary d1c9df043ca3c5a55afbf347da3ad20e25a516c0 HEAD -- . ':!thirdparty/moltenvk' > "$ROOT/mac/rexglue-sdk.patch"
if [ $# -gt 2 ]; then
    clean "$3"
    git -C "$3" diff "$(git -C "$3" rev-list --max-parents=0 HEAD)" HEAD > "$ROOT/sdk-patches/05-improvements.patch"
fi
git -C "$ROOT" status --short
