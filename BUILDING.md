# Building

This repository holds our own code and patches. The scripts fetch the projects they belong to at fixed commits. You need
your own Ridge Racer 6 (USA) disc image, also to build: our code follows the translated program, and the scripts compare
the finished app with it to make sure that nothing of the game got in.

Everything goes to `work` (about 10 GB with the compiler), finished apps to `dist`. **Never pass on anything from
`work`:** it holds the game and code made from it.

## Android

On a Mac (tested) or on Linux (not tested):

```sh
brew install cmake ninja python
brew install --cask temurin@17 android-commandlinetools
sdkmanager "platform-tools" "platforms;android-36" "build-tools;36.0.0" "ndk;29.0.14206865"
```

`sdkmanager` shows Google's licences, which you have to accept yourself. On a Mac you also need
`xcode-select --install`. If the Android SDK is somewhere else, set `ANDROID_HOME`.

```sh
android/scripts/setup.sh                       # fetch the projects, apply the patches
android/scripts/codegen.sh /path/to/disc.iso   # or the extracted folder
android/scripts/build_compiler.sh              # once: clang and lld for the device
android/scripts/build_apk.sh                   # add "install" to install it by USB
SMALLEST=1 android/scripts/build_apk.sh        # for a release: packed more tightly, takes minutes longer
```

The APK is `work/build/apk/nitrous-racing-six.apk`, signed with a test key of your own (`work/debug.keystore`).
`sign_release.sh` signs it with a release key.

| Script | What it does |
|---|---|
| `make_kit.py` | puts together what the app needs to build the game on the device |
| `check_apk.py` | refuses an APK with anything of the game in it |
| `test_builder.sh` | builds the game on this computer the way the app does on the device |
| `test_saves.sh` | tests the export and import of saves on this computer |
| `collect_licenses.py` | collects the licences for the APK |
| `logs.sh` | fetches the logs from the device by USB |

## Mac

Xcode 16 or later, and `brew install cmake ninja python`.

```sh
mac/build.sh "/path/to/Ridge Racer 6 (USA).iso"
```

makes `dist/Nitrous Racing Six.app` and a `.zip` of it.

## Publishing an app

Whoever passes on an app has to offer its source too (GPL). `tools/source-archive.sh` packs everything the apps are built
from, the fetched projects included, into `dist/NitrousRacingSix-<version>-source.tar.xz`. Put it beside the apps, so that
it stays available when one of those projects disappears.

## Changing the code

The game's code is in `work/RidgeRacer6-Recompilation/src`, for both systems. Commit your changes there, and in the
SDK if you change it; `tools/export-patches.sh` writes them back to the patches.

| Folder | What it is |
|---|---|
| `android/app` | the Android app: setup, building on the device, controls on the screen, drivers |
| `game-patches` | our changes to RidgeRacer6-Recompilation: menu, settings, shader list, Mac app |
| `sdk-patches` | changes to the ReXGlue SDK for Android |
| `work/RidgeRacer6-Recompilation/native` | the native renderer, part of `game-patches`; see its `README.md` |
| `mac/rexglue-sdk.patch` | changes to the ReXGlue SDK for the Mac |
