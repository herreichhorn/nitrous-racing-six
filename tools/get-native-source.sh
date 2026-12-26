#!/usr/bin/env bash
# What the native renderer needs besides our own code, for Android and the Mac alike.
#   tools/get-native-source.sh <folder> <RidgeRacer6-Recompilation, with our changes>
# plume (MIT) draws with Vulkan; XenosRecomp (MIT) translates the game's shaders, on the player's device. The shader
# compiler DXC (dxc-bin, University of Illinois/NCSA) only runs here, for the renderer's own shaders.
set -euo pipefail
DEST=$1
if [ -f "$DEST/.nitrous-ready" ]; then exit 0; fi
[ ! -e "$DEST" ] || { echo "ERROR: $DEST is not complete. Remove it and start again." >&2; exit 1; }
echo "== Native renderer: plume, XenosRecomp and DXC (large download) =="
fetch() {  # <folder> <url> <commit>
    git init -q "$DEST/$1"
    git -C "$DEST/$1" remote add origin "$2"
    git -C "$DEST/$1" fetch -q --depth 1 origin "$3"
    git -C "$DEST/$1" checkout -q --detach FETCH_HEAD
}
mkdir -p "$DEST"
fetch plume https://github.com/stuken/plume.git 2f9fb4cbe387282b65de6b0390627b045248af7b
git -C "$DEST/plume" submodule update -q --init --depth 1 contrib/volk contrib/Vulkan-Headers contrib/VulkanMemoryAllocator
fetch XenosRecomp https://github.com/stuken/reblue-XenosRecomp.git 63a5e0fa89cf2d45101726256e79e0881bf32d38
git -C "$DEST/XenosRecomp" submodule update -q --init --depth 1 thirdparty/dxc-bin
git -C "$DEST/plume" apply --index "$2/native/patches/plume.patch"
touch "$DEST/.nitrous-ready"
