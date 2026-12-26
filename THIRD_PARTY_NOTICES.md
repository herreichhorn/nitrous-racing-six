# Where everything comes from

No file of the game and no code translated from it is in this repository or in the apps.

## Projects this one is made from

| Project | Authors | What is used | Licence |
|---|---|---|---|
| [RidgeRacer6-Recompilation](https://github.com/Sirhalo23/RidgeRacer6-Recompilation) `50d1c9d` | Sirhalo23, Alan Bradburne | the recompilation project and its fixes; `game-patches` changes it | BSD-3-Clause |
| [ReXGlue SDK](https://github.com/rexglue/rexglue-sdk) 0.10.0 | Tom Clay, with parts of [Xenia](https://xenia.jp) by Ben Vanik and the Xenia contributors | the translator and the runtime | BSD-3-Clause |
| [rexglue-sdk, fork](https://github.com/Sirhalo23/rexglue-sdk) `d1c9df0` | Sirhalo23 | the SDK of the Mac app, and `sdk-patches/00` (adapted) | BSD-3-Clause |
| Pull requests [1](https://github.com/Sirhalo23/rexglue-sdk/pull/1) and [5](https://github.com/Sirhalo23/rexglue-sdk/pull/5) to that fork | Alan Bradburne | driver cache, presenter, timers, measurements; part of `mac/rexglue-sdk.patch` and `sdk-patches/05` | BSD-3-Clause |
| [xenia-edge](https://github.com/has207/xenia-edge) `f61c88877` | has207 and the Xenia contributors | the way to collect memory copies before the drawing, adapted in the SDK of both apps | BSD-3-Clause |
| [rr6](https://github.com/stuken/rr6) `bbb6cd9` | stuken | the native renderer, changed: `native` in RidgeRacer6-Recompilation | 0BSD |
| re:Blue, in the project above | Tom Clay | large parts of that renderer, named in the files | BSD-3-Clause |
| [plume](https://github.com/stuken/plume) `2f9fb4c` | renderbag, stuken | draws with Vulkan; `native/patches/plume.patch` changes it | MIT |
| [XenosRecomp](https://github.com/stuken/reblue-XenosRecomp) `63a5e0f` | hedge-dev, stuken and others | translates the game's shaders on the player's device | MIT |

## Android only

| Project | Authors | What is used | Licence |
|---|---|---|---|
| [fh2-recompiled](https://github.com/Gabrick75/fh2-recompiled) `6f88eec`, folder `sdk` | Gabrick75 | the ReXGlue SDK with its Android layer | `sdk`: BSD-3-Clause as stated there, with parts of the GPL-3.0 projects below |
| [nfsmw-android](https://github.com/codepdbh/nfsmw-android) | codepdbh | parts of the Android layer, loading of graphics drivers; the controls on the screen (`TouchControlsView.java`) go back to it | GPL-3.0 |
| [NFSMW-Recompiled](https://github.com/madelrandel-blip/NFSMW-Recompiled) | madelrandel-blip | the project the ones above and below started from | GPL-3.0 |
| [nfsmw-nx](https://github.com/StevensND/nfsmw-nx) | StevensND | changes to the SDK | GPL-3.0 |
| [NFSMW-Recompiled-Mobile](https://github.com/victorgbd/NFSMW-Recompiled-Mobile) | victorgbd | changes to the SDK's graphics part, loading of graphics drivers | GPL-3.0 |
| [ff13-lr-recomp](https://github.com/Lazaer-YZY/ff13-lr-recomp) | Lazaer-YZY | the arrangement of the controls on the screen | GPL-3.0 |
| [ShiftGlue SDK](https://github.com/arcanite24/shiftglue-sdk) | arcanite24 and contributors | HDR output in the SDK (not used by this app) | BSD-3-Clause |
| [borderlands-2-android-recomp](https://github.com/james2doyle/borderlands-2-android-recomp) | nf-36, james2doyle | the app's shell, the build's structure and `sdk-patches/01` to `04`, all changed | BSD-3-Clause ([text](licenses/BSD-3-Clause-app-shell.txt)) |
| [XDroid360](https://github.com/udarmolota/XDroid360) | udarmolota | the idea of building on the device, and the options for building the compiler | MIT ([text](licenses/MIT-XDroid360.txt)) |
| [LLVM](https://llvm.org) 21.1.8 | the LLVM project | clang and lld, unchanged, as programs in the app | Apache-2.0 with LLVM exceptions |
| [Android NDK](https://developer.android.com/ndk) r29 | Google and others | headers, start files and link libraries in the kit, `libc++_shared.so` | see the `NOTICE` in the app |
| [libadrenotools](https://github.com/bylaws/libadrenotools) | Billy Laws | loads another graphics driver | BSD-2-Clause |

Because of the GPL-3.0 parts the Android app as a whole is under the GPL-3.0. The Turnip drivers are not part of it;
the player adds them.

## Libraries in the SDK

| Library | Licence |
|---|---|
| [SDL3](https://libsdl.org) | zlib |
| [FFmpeg](https://ffmpeg.org) (libavcodec, libavutil), without its GPL-only parts | LGPL-2.1-or-later |
| [libmspack](https://www.cabextract.org.uk/libmspack/) by Stuart Caie | LGPL-2.1 |
| PowerPC disassembler from [GNU binutils](https://www.gnu.org/software/binutils/), only in the translator | GPL-2.0-or-later |
| [MoltenVK](https://github.com/KhronosGroup/MoltenVK) (Mac), [Vulkan-Loader](https://github.com/KhronosGroup/Vulkan-Loader), [SPIRV-Tools](https://github.com/KhronosGroup/SPIRV-Tools) | Apache-2.0 |
| [Vulkan-Headers](https://github.com/KhronosGroup/Vulkan-Headers), [SPIRV-Headers](https://github.com/KhronosGroup/SPIRV-Headers) | MIT, Apache-2.0 |
| [glslang](https://github.com/KhronosGroup/glslang), also in the native renderer | BSD-3-Clause and others |
| in plume: [volk](https://github.com/zeux/volk) (MIT), Vulkan-Headers, Vulkan Memory Allocator, [metal-cpp](https://developer.apple.com/metal/cpp/) (Mac, Apache-2.0) | see here and below |
| [CLI11](https://github.com/CLIUtils/CLI11), [Tracy](https://github.com/wolfpld/tracy) | BSD-3-Clause |
| [xxHash](https://github.com/Cyan4973/xxHash) | BSD-2-Clause |
| [utfcpp](https://github.com/nemtrif/utfcpp) | BSL-1.0 |
| [Dear ImGui](https://github.com/ocornut/imgui), [fmt](https://github.com/fmtlib/fmt), [spdlog](https://github.com/gabime/spdlog), [inja](https://github.com/pantor/inja), [toml++](https://github.com/marzer/tomlplusplus), [SIMDe](https://github.com/simd-everywhere/simde), [o1heap](https://github.com/pavel-kirienko/o1heap), [Vulkan Memory Allocator](https://github.com/GPUOpen-LibrariesAndSDKs/VulkanMemoryAllocator), disruptorplus by Lewis Baker, AES-128 by LuoPeng, `renderdoc_app.h`, TinySHA1 | MIT |
| [SDL_GameControllerDB](https://github.com/mdqinc/SDL_GameControllerDB) | zlib |
| [stb_image](https://github.com/nothings/stb), tiny-AES-c, the Rijndael and DES code | public domain |

**The translator** (`Helpers/rexglue` in the Mac app, `librexglue_tool.so` in the APK) is a program of its own. Because of
the disassembler it is, as a whole, under the GNU GPL, version 2 or later. Its source is the ReXGlue SDK as the scripts of
this repository fetch and patch it.

**FFmpeg and libmspack:** everything needed to rebuild the apps with changed versions of them is fetched by the same
scripts.

**The shader compiler** [DXC](https://github.com/microsoft/DirectXShaderCompiler) (University of Illinois/NCSA) compiles the
renderer's own shaders when the apps are built. It is not part of them.

The full texts of the licences are in the apps: `assets/licenses` in the APK, `Contents/Resources/licenses` in the Mac app.

## Our own

The app icon, the menu, the 1080p mode and the builder on the device. The sound of the achievements is Sirhalo23's own.
