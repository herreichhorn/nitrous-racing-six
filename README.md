# Nitrous Racing Six

An unofficial, fan-made native version of **Ridge Racer 6** (Xbox 360, 2005) for **Android** and **Mac**. 

I love gaming, but I'm no developer. Still I wanted to have **Ridge Racer 6** running on my AYN Odin 3 Portal. So yes, I'm absolutely transparent about it: this application that I mainly made for myself, was created by heavily relying on AI. Specifically Claude Code (surprise!). As I hate AI slop, I tried to make it the best that I can, did quite a lot of testing, trying to optimize the application and adding some enhancement. If you also want to play the game on your Android handheld today, please feel free to use **Nitrous Racing Six**.

The app contains nothing of the game. You bring your own disc: at the first start the app reads your `.iso`,
translates the game's program and builds it for your device. After that it starts the game right away.

> **You need your own copy of Ridge Racer 6 for the Xbox 360, USA version** (title ID `4E4D07D3`), as an `.iso` file.
> Other versions are not supported. Do not ask for the game here, and do not pass on the game files or the program
> that the app builds from them.

This is not affiliated with or endorsed by Bandai Namco Entertainment, who own Ridge Racer and its trademarks.

**Status: 0.1, the first public version.** It has been tested on three devices: an AYN Odin 3 Portal, an AYN Thor and a
MacBook Air with an M5.

## Main features

- a native renderer: the game's own graphics calls are drawn with Vulkan, no graphics chip is emulated. However, the emulated
  graphics are still there as a second choice (*Advanced, Renderer*) including device specific presets: *Performance*, *Enhanced* and *Sharp*
- resolution: 1280x720 like on the Xbox 360, 1920x1080 or, on a fast enough chip, 2560x1440, on the Mac also 3840x2160
- optimized to hold 60 frames per second with optimal clocks not to cause any stutters on your handheld's display
- anti-aliasing (FXAA or MSAA) and texture filtering
- additional graphical enhancements, each of them optional: ambient occlusion, glossy reflections, finer glow, motion blur
  and colour looks. Hold *Y* in the app's menu on your handheld to compare with the original
- option for skipping the logos at the start
- export and import of your saves

![The same moment of a race, before and after](docs/images/before-after.jpg)

[More pictures, and how it became efficient and even](docs/picture-and-performance.md)

## Android

**You need** a 64-bit ARM device with Android 10 or later, a fast graphics chip with Vulkan, and about 7 GB of free
space besides the `.iso`. What I measured, with the Turnip driver named below:

| Device | Chip | Picture | Frame rate |
|---|---|---|---|
| AYN Odin 3 Portal | Snapdragon 8 Elite, Adreno 830 | *Enhanced*: 1920x1080, MSAA 4x, all effects | 60 fps |
| | | 2560x1440, FXAA, ambient occlusion | 60 fps |
| | | 2560x1440, MSAA 4x | at its limit |
| AYN Thor | Snapdragon 8 Gen 2, Adreno 740 | *Performance*: 1280x720, FXAA | 60 fps |
| | | *Enhanced*: 1280x720, FXAA, reflections, glow | 60 fps |
| | | *Sharp*: 1920x1080, FXAA | about 60 fps, driven only briefly |
| | | 1920x1080, MSAA 4x, all effects | about 32 fps |

On Adreno chips with a number below 820, such as the Thor's, the three modes are lighter, as the table shows. The app
starts with *Performance* there and offers no more than 1920x1080. I have not tested slower chips. Below 60 frames per second
the game itself runs slower, because its speed is tied to them.

1. Install `NitrousRacingSix-<version>-android.apk`. Android asks whether you allow apps from this source.
2. **Snapdragon: choose a Turnip driver first.** Press *Graphics driver…* and pick a Turnip driver as a `.zip` file. I
   used the ones by [StevenMXZ](https://github.com/StevenMXZ/Adreno-Tools-Drivers/releases):

   | Graphics chip | File |
   |---|---|
   | Adreno 8xx (Odin 3) | `Turnip_Gen8_V41.zip` |
   | Adreno 7xx (Thor) | `Turnip_v27.0.0-R4.zip` |

   All numbers above are with it. A driver is a program that runs inside the app: only use one from a source you trust.
3. Press *Choose disc image…* and pick your `.iso`. The app copies the game files (6.5 GB) and builds the game. Building
   takes about a minute on an Odin 3. Leave the app open meanwhile.

**The menu** opens with *Back*, with the controller's home button, with *MENU* on the screen, or by holding Back + Start
for a second. Its last page, *Advanced*, has the graphics driver, your saves and the log.

Leaving the app in the middle of a race opens the menu too, so the race waits for you.

**Without a controller:** tap *MENU*, then *Settings, Advanced, Touch controls* for buttons on the screen. They are off at
first. Playing on a phone without a controller has not been tested.

If the game ends within its first 30 seconds, the next start opens a page on which you can change the driver and the
settings as a failsafe.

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

- An effect that is shown for the first time can cause a brief compilation stutter.
- Changing the resolution during a race is possible but makes the picture hang for a moment.
- Playing over the network does not work.

**Something wrong?** In the menu choose *Advanced, Save log* and attach the `.zip` to an issue, with your device and what
you did. It contains your device's model, the system's version, the graphics driver, your settings and player name, the controllers
that were connected, when you played and, on Android after a crash, the system's report of it. It contains nothing of the
game. Have a look at it before you post it. (On the Mac use *Save log* rather than the files themselves: it takes out the name
of your user account.)

## Building it yourself

See [BUILDING.md](BUILDING.md).

## Thanks

This project stands on the work of others, above all:

- [Sirhalo23](https://github.com/Sirhalo23/RidgeRacer6-Recompilation), whose recompilation of Ridge Racer 6 and its many
  fixes are the heart of it
- [ReXGlue](https://github.com/rexglue/rexglue-sdk) by Tom Clay and [Xenia](https://xenia.jp) by Ben Vanik and
  contributors, which translate and run Xbox 360 programs
- [stuken](https://github.com/stuken/rr6), whose native renderer for Ridge Racer 6 is what mine is made from, with parts of
  re:Blue by Tom Clay, and the authors of [plume](https://github.com/renderbag/plume) and
  [XenosRecomp](https://github.com/hedge-dev/XenosRecomp), on which it stands
- [Alan Bradburne](https://github.com/abradburne), who brought the game to the Mac
- [Gabrick75](https://github.com/Gabrick75/fh2-recompiled), [codepdbh](https://github.com/codepdbh/nfsmw-android),
  [StevensND](https://github.com/StevensND/nfsmw-nx), [victorgbd](https://github.com/victorgbd/NFSMW-Recompiled-Mobile) and
  [james2doyle](https://github.com/james2doyle/borderlands-2-android-recomp) for their work on Android
- [XDroid360](https://github.com/udarmolota/XDroid360) for the idea of building on the device

Much of the code here was written with the help of Claude, an AI model by Anthropic. As mentioned above, a tried my best to make this app safe to use. Also I tried to make sure it runs with as few permissions as possible, not connecting to the internet and designing it to not use any personal data, but you will use it at your own risk, so accordingly I deny any liability for any harm to your hardware or software that might occurr.

## Licence

This repository is under the **GNU General Public License, version 3** ([LICENSE](LICENSE)), except for the folders
`game-patches` and `mac`, which are under the BSD 3-Clause License ([mac/LICENSE](mac/LICENSE)). Where everything comes
from is in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
