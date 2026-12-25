# Nitrous Racing Six

An unofficial, fan-made native version of **Ridge Racer 6** (Xbox 360, 2005) for **Android** and the **Mac**.

The app contains nothing of the game. You bring your own disc: at the first start the app reads your `.iso`,
translates the game's program and builds it for your device. After that it starts the game right away.

> **You need your own copy of Ridge Racer 6 for the Xbox 360, USA version** (title ID `4E4D07D3`), as an `.iso` file.
> Other versions are not supported. Do not ask for the game here, and do not pass on the game files or the program
> that the app builds from them.

Not affiliated with or endorsed by Bandai Namco Entertainment, who own Ridge Racer and its trademarks.

**Status: 0.1, the first public version.** It has been tested on three devices: an AYN Odin 3 Portal, an AYN Thor and a
MacBook Air with an M5.

## What it can do

- 1280x720 like on the Xbox 360, or sharper at 1920x1080 or 2560x1440 (needs a much faster graphics chip; not offered
  on slower Adreno chips, see below)
- 60 frames per second (more is not possible: the game's speed is tied to it)
- anti-aliasing (FXAA) and texture filtering
- a menu in the game for picture, sound, player name and language, with the modes *Performance* and *Quality*
- skipping the logos at the start
- export and import of your saves

## Android

**You need** a 64-bit ARM device with Android 10 or later, a fast graphics chip with Vulkan, and about 7 GB of free
space besides the `.iso`. What we measured, with the Turnip driver named below:

| Device | Chip | 1280x720 | 1920x1080 |
|---|---|---|---|
| AYN Odin 3 Portal | Snapdragon 8 Elite, Adreno 830 | not measured | steady 60 fps |
| AYN Thor | Snapdragon 8 Gen 2, Adreno 740 | 48 to 60 fps, depending on the scene | 30 to 50 fps |

Because of that the app only offers 1280x720 on Adreno chips with a number below 820. Chips slower than the Adreno 740
have not been tested. Below 60 frames per second the game itself runs slower, because its speed is tied to them.

1. Install `NitrousRacingSix-<version>-android.apk`. Android asks whether you allow apps from this source.
2. **Snapdragon: choose a Turnip driver first.** Press *Graphics driver…* and pick a Turnip driver as a `.zip` file. We
   used the ones by [StevenMXZ](https://github.com/StevenMXZ/Adreno-Tools-Drivers/releases):

   | Graphics chip | File |
   |---|---|
   | Adreno 8xx (Odin 3) | `Turnip_Gen8_V41.zip` |
   | Adreno 7xx (Thor) | `Turnip_v27.0.0-R4.zip` |

   On the Odin 3 at 1080p the game ran at a steady 60 frames per second with it, and at 55 to 58 in races with the
   device's own driver. A driver is a program that runs inside the app: only use one from a source you trust.
3. Press *Choose disc image…* and pick your `.iso`. The app copies the game files (6.5 GB) and builds the game. Building
   takes about a minute on an Odin 3. Leave the app open meanwhile.

**The menu** opens with *Back*, with the controller's home button, with *MENU* on the screen, or by holding Back + Start
for a second. Its last page, *Advanced*, has the graphics driver, your saves and the log.

**Without a controller:** tap *MENU*, then *Settings, Advanced, Touch controls* for buttons on the screen. They are off at
first.

If the game ends within its first 30 seconds, the next start opens a page on which you can change the driver and the
settings.

**Updates:** install the new version over the old one. Your saves stay, and the app builds the game again by itself,
without the `.iso`. Removing the app removes your saves too: use *Advanced, Export saves* first.

## Mac

**You need** macOS 14 or later and about 7 GB of free space. It has been tested on Apple silicon only. Building needs
Apple's free command line tools; the app offers to install them.

1. Unzip `NitrousRacingSix-macOS-arm64.zip` and move *Nitrous Racing Six* to your Applications folder.
2. Open it. The app is not signed with a paid Apple account, so macOS stops it the first time. Then go to **System
   Settings, Privacy & Security**, scroll down and press **Open Anyway**.
3. Choose your `.iso`. Copying takes a while; building takes about half a minute on an M5.

*Esc* opens the menu. Hold *Option* while the app starts to build the game again. Saves, settings and logs are in
`~/Library/Application Support/Nitrous Racing Six/`.

## Known problems

- An effect that is shown for the first time can cause a short stutter. The app builds most of them before the start.
- On the Odin 3 the graphics chip hung once in all our tests, which ended the game. We do not know why.
- 120 Hz displays show the game at 60.
- Playing over the network does not work.

**Something wrong?** In the menu choose *Advanced, Save log* and attach the `.zip` to an issue, with your device and what
you did. The log contains your device's name and your player name, but nothing of the game.

## Building it yourself

See [BUILDING.md](BUILDING.md).

## Thanks

This project stands on the work of others, above all:

- [Sirhalo23](https://github.com/Sirhalo23/RidgeRacer6-Recompilation), whose recompilation of Ridge Racer 6 and its many
  fixes are the heart of it
- [ReXGlue](https://github.com/rexglue/rexglue-sdk) by Tom Clay and [Xenia](https://xenia.jp) by Ben Vanik and
  contributors, which translate and run Xbox 360 programs
- [Alan Bradburne](https://github.com/abradburne), who brought the game to the Mac
- [Gabrick75](https://github.com/Gabrick75/fh2-recompiled), [codepdbh](https://github.com/codepdbh/nfsmw-android),
  [StevensND](https://github.com/StevensND/nfsmw-nx), [victorgbd](https://github.com/victorgbd/NFSMW-Recompiled-Mobile) and
  [james2doyle](https://github.com/james2doyle/borderlands-2-android-recomp) for their work on Android
- [XDroid360](https://github.com/udarmolota/XDroid360) for the idea of building on the device

Much of the code here was written with the help of Claude, an AI model by Anthropic.

## Licence

This repository is under the **GNU General Public License, version 3** ([LICENSE](LICENSE)), except for the folders
`game-patches` and `mac`, which are under the BSD 3-Clause License ([mac/LICENSE](mac/LICENSE)). Where everything comes
from is in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
