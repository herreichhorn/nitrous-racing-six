# Picture, efficiency and even frames

What this version adds to the game's picture, why it still needs less of the graphics chip than emulation, and how the
frames come out evenly. All numbers are my own measurements, with the device they were taken on. The Odin 3 ran with the
Turnip driver named in the [README](../README.md).

## Before and after

![The same moment of a race before and after: the whole picture, the car, and barriers beside the road](images/before-after.jpg)

Both sides show the same frame: the race stood still while I changed the settings. Taken on the Mac.

- **Top:** the motion blur. The surroundings blur, your own car stays sharp.
- **Middle:** light and shadow. Before, the exhaust pipes shine although they are below the car, and the wing throws no shadow.
  After, both are in the shade, and the sky shows in the paint and the window.
- **Bottom:** edges and textures, enlarged. The motion blur is off here, to compare them fairly.

"Before" is the game at the Xbox 360's 1280x720 with nothing added. "After" is the mode *Enhanced* on the Mac, at
2560x1440. On Android it is 1920x1080; slower chips, such as the AYN Thor's, get a lighter one at 1280x720. Each part can be
switched off in the menu, and holding *Y* there shows the original effects and colours again.

| | What it does |
|---|---|
| Resolution | 1920x1080 or 2560x1440, on the Mac up to 3840x2160 |
| MSAA 4x or FXAA | smooth edges; MSAA keeps the picture sharper |
| Texture filtering 16x | the road stays clear into the distance |
| Ambient occlusion | soft shadows where things meet: under cars, in corners, between trees and houses |
| Reflections | sky and lights shine in the paint |
| Glow | lights get a bright core and a wide, soft halo |
| Motion blur | the surroundings blur along the way they moved; your own car stays sharp |
| Colours | as they were, or like a photo, a film or more vivid |

The four colour looks:

![Original, Natural, Film and Vivid](images/colours.jpg)

The models and textures are the game's own. Nothing is redrawn or made up. The pictures show Ridge Racer 6 by Bandai Namco
Entertainment, who hold the rights to it. This project is not connected to them.

## The first step: a stutter on the Mac

On the first day the game already ran on the Mac, but not evenly: 52 frames per second in a race, and one frame in seven came
late.

![Time per frame in two races, before and after](images/frame-times.svg)

It was not the shaders, as I first thought: with all of them ready the frame rate stayed the same. The graphics chip had too much
to do. A frame was drawn in about 190 passes, because some 240 small copies of data kept interrupting the drawing. Each
interruption makes a chip like this one store its picture and load it again. Now the copies are collected and done before
the drawing starts. The idea is from [xenia-edge](https://github.com/has207/xenia-edge).

| MacBook Air M5, 1280x720, emulated graphics, in a race | Before | After |
|---|---|---|
| Frames per second | 52 | 60 |
| Late frames | 15 % | none |
| Time of the graphics chip per frame, median | 15.9 ms | 11.4 ms |
| Load of the processor, all threads together | about 260 % of a core | about 47 % |

The last line is from two more repairs the same evening: two threads ran in circles while they waited, and now they sleep.

A few single stutters were left, 12 to 14 late frames in half a minute of racing. They came from a small difference between
systems: on the Mac the file with the known shaders was read from its end instead of its start, so it always seemed empty and
everything was built anew in the middle of the race. With that repaired, and with the known shaders built before the start,
no late frame was left in three of four test races, and two in the other.

## Where the efficiency comes from now

Those first versions imitated the console's graphics chip command by command. Now the game's calls
to Direct3D are answered by a renderer that speaks Vulkan. It is based on [stuken's rr6](https://github.com/stuken/rr6).

Time of the graphics chip per frame, in a race at 1280x720:

| | Emulated | Native |
|---|---|---|
| MacBook Air M5 | 11.5 ms | 6.0 ms |
| AYN Thor | about 11 ms | about 7.5 ms |

The Thor's times are calculated from the clock and the load of its graphics chip, for its full clock of 680 MHz. They are from
different races, both with FXAA. On the AYN Odin 3 the frame rate shows the difference: at 2560x1440 without anti-aliasing it
went from 44 to 60 frames per second.

I then looked at what is drawn in each frame, and took out what was done twice:

- FXAA ran twice, and after a copy of the whole picture. Now it runs once and does the job of that copy.
- Three more copies of the whole picture are gone. Where the old content is replaced anyway, two images trade places.
- What is about to be overwritten is no longer loaded into the graphics chip's own memory first.
- After the 3D scene, 10 instead of 16 bits per colour are enough on Android.

On the M5 at four times the original width and height this took FXAA frames from 18.5 to 9.0 ms. On the Odin 3 at 2560x1440 with
FXAA a frame went from about 17 to about 8.6 million clock cycles, half the work for the same picture.

The console's program waits in loops that ask again and again whether something is done. On the
Xbox 360 that did no harm; here it kept a processor core at full load. The program now sleeps between the
questions: 34 % of one core instead of 118 % (M5). How long it sleeps matters too. With half a millisecond instead of a tenth the
processor wakes up a third as often and needs about half the power in a race: 0.9 instead of 1.7 watts (M5, with the display
off).

The effects are made to cost little. Ambient occlusion is calculated at a limited size and laid over the full picture
along the edges of things. The colour looks and the reflections take the place of steps the game has anyway, instead of adding new
ones. They are not free, though: on a graphics chip that is busy already they can cost more than half as much again.

## How the frames come out evenly

Ridge Racer 6 ties its speed to 60 frames per second. An average of 60 is not enough, though: if one frame stays on the
display for two refreshes, you see a small jerk.

- On Android the display sets the pace: the app asks for the display's 60 Hz mode and lets each refresh release the next
  frame. A timer of its own, which the app had first, drifts against the display, so that every now and then a frame misses its
  refresh.
- A frame has 16.7 ms. Everything above that is saved leaves room for busy scenes.
- The game's shaders are translated while it starts, all 176 of them, in about a quarter of a second on the
  M5. The 151 combinations of shaders and settings that I saw the game use are then prepared in the background, so that
  few have to be built in the middle of a race. On Android the driver's results are kept for the next start.
- Every 30 seconds the log says how many frames came late, so I do not have to trust my eyes.

On the Odin 3 at 2560x1440 with FXAA, 1 of about 37,900 frames came late in 14 minutes. At 1920x1080 in *Enhanced* it was 1 in 90
seconds of racing. On the AYN Thor in *Performance*, at 1280x720, it was 1 of about 7,200 in two minutes.

It is not perfect: an effect that appears for the first time can still cause a short stutter, and changing the resolution
makes the picture hang for up to 0.2 seconds (M5).
