#!/usr/bin/env python3
"""The licences of everything in the APK, for its assets: collect_licenses.py <folder> <NDK> <plume and XenosRecomp>"""
import shutil
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[2]
work, target = root / "work", Path(sys.argv[1])
target.mkdir(parents=True, exist_ok=True)
index = ["Nitrous Racing Six for Android as a whole: GNU GPL version 3 (GPL-3.0.txt).",
         "It contains:", ""]
# These say it in their sources.
described = {
    "crypto": "Rijndael and DES: public domain. TinySHA1: MIT-style, by Saurav Mohapatra.",
    "disasm": "in the translator (librexglue_tool.so), from GNU binutils: GPL version 2 or later.",
    "disruptorplus": "MIT, by Lewis Baker.",
    "dxbc": None, "dxc": None, "pe": None,  # headers for Windows, nothing of them in here
    "ffmpeg-overlay": None,                 # our build files for FFmpeg-core
    "renderdoc": "renderdoc_app.h: MIT, by Baldur Karlsson.",
    "stb": "stb_image: public domain, by Sean Barrett.",
    "tiny-aes-c": "public domain (Unlicense).",
}
parts = [("Nitrous Racing Six, app", root / "LICENSE", "GPL-3.0.txt"),
         ("Parts of the app", root / "licenses/BSD-3-Clause-app-shell.txt", "app-parts.txt"),
         ("RidgeRacer6-Recompilation", work / "RidgeRacer6-Recompilation/LICENSE", None),
         ("ReXGlue SDK, from Xenia", work / "sdk/LICENSE", "rexglue-sdk.txt"),
         ("libmspack", work / "sdk/thirdparty/libmspack/libmspack/COPYING.LIB", "libmspack.txt"),
         ("Idea and options for the compiler, XDroid360", root / "licenses/MIT-XDroid360.txt", "xdroid360.txt"),
         ("Origins", root / "THIRD_PARTY_NOTICES.md", "THIRD_PARTY_NOTICES.md"),
         ("Android NDK", Path(sys.argv[2]) / "NOTICE", "android-ndk.txt"),
         ("clang and lld (LLVM)", work / "compiler/ready/LICENSE.TXT", "llvm.txt")]
native, game = Path(sys.argv[3]), work / "RidgeRacer6-Recompilation/native"
parts += [("Native renderer, from stuken/rr6", game / "licenses/rr6-LICENSE.txt", "native-renderer-rr6.txt"),
          ("Native renderer, parts from re:Blue", game / "licenses/reblue-BSD-3-Clause.txt", "native-renderer-reblue.txt"),
          ("plume", native / "plume/LICENSE", "plume.txt"),
          ("volk, in plume", native / "plume/contrib/volk/LICENSE.md", "plume-volk.txt"),
          ("Vulkan-Headers, in plume", native / "plume/contrib/Vulkan-Headers/LICENSE.md", "plume-Vulkan-Headers.txt"),
          ("Vulkan Memory Allocator, in plume", native / "plume/contrib/VulkanMemoryAllocator/LICENSE.txt",
           "plume-VulkanMemoryAllocator.txt"),
          ("XenosRecomp", native / "XenosRecomp/LICENSE.md", "XenosRecomp.txt")]
for folder in sorted((work / "sdk/thirdparty").iterdir()):
    if folder.is_dir() and folder.name != "libmspack":
        if folder.name in described:
            continue
        for pattern in ("LICENSE*", "LICENCE*", "COPYING*", "license*", "Copyright*"):
            found = sorted(p for p in folder.glob(pattern) if p.is_file())
            if found:
                parts += [(folder.name, p, f"{folder.name}-{p.stem}.txt") for p in found]
                break
        else:
            print(f"no licence file: thirdparty/{folder.name}")
for name, source, file in parts:
    if not source.is_file():
        print(f"no licence file: {name} ({source.name})")
        continue
    file = file or f"{name}.txt"
    shutil.copyfile(source, target / file)
    index.append(f"{name}: {file}")
index += [""] + [f"{name}: {text}" for name, text in described.items() if text]
index += ["", "The translator (librexglue_tool.so) is a program of its own and, because of disasm, as a whole",
          "under the GPL version 2 or later. The sources of everything: see THIRD_PARTY_NOTICES.md."]
index += ["libc++ and the start files are from the Android NDK: Apache-2.0 with LLVM exceptions (android-ndk.txt)."]
(target / "INDEX.txt").write_text("\n".join(index) + "\n")
