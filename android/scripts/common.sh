# Shared by the other scripts. Works with the bash 3.2 that macOS has.
set -euo pipefail
ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)
WORK=${RR6_WORK:-$ROOT/work}
SDK=$WORK/sdk
GAME_SRC=$WORK/RidgeRacer6-Recompilation
GAME=$WORK/game
XEX_SHA256=39d3c0004ec62aeb0fe3e7e1889cf25d98fbd27987b6bc6b5ff30a56ffba6c00

die() { echo "ERROR: $*" >&2; exit 1; }
need() { command -v "$1" >/dev/null 2>&1 || die "$1 is missing. $2"; }
sha256() {
    if command -v shasum >/dev/null 2>&1; then shasum -a 256 "$1"; else sha256sum "$1"; fi | awk '{print $1}'
}
jobs_default() { getconf _NPROCESSORS_ONLN 2>/dev/null || echo 4; }
JOBS=${JOBS:-$(jobs_default)}
case "$(uname -s)" in
    Darwin) HOST=darwin-x86_64 ;;  # the NDK's folder name; its tools run on Apple Silicon too
    Linux) HOST=linux-x86_64 ;;
    *) die "This system is not supported." ;;
esac
