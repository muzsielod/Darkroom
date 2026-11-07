# Darkroom

Shoot JPEG on an old Sony Android camera (A7, A5100 ...). Darkroom develops each new JPEG on the
camera into `DRKxxxxx.JPG` with a film look. Slow on purpose, but easy on the hardware.

RAW decoding was tried and dropped: the camera runs out of memory on 24 MP files and restarts.
Shoot RAW+JPEG instead; you keep the ARW, the original JPEG and get the DRK file as a third.

**Status:** the film look includes optional colour-noise removal (chroma only, grain and detail kept, edges
protected), tone curve and colour per stock, halation glow and grain. JPEGs are developed at half
size by default (or full size, see Options), in strips. Existing resolution preferences are preserved.
Known gaps: no EXIF is copied, and portrait orientation
is not applied yet.

## Use
The home screen looks like the back of a film camera: built-in films have original,
film-inspired card artwork, with the name on a label strip below. Custom films retain
their text badge unless they select a built-in artwork. Each loaded film is one slide,
in an endless loop.

| Navigation wheel (camera) | Touch (phone/tablet) | Action |
|---|---|---|
| Right / Left | Swipe left / right | Next / previous film |
| Centre (OK) | Tap | Load film and start watching |
| Up | Swipe up | Options |
| Down | Swipe down | Pick existing JPEGs (browser is limited to DCIM) and develop them |
| MENU | | Start watching and minimize from home |
| Delete / Back | | Go back one screen; on the home screen asks Exit or Minimize |
| Shutter half/full press | | Minimize the app without stopping an active watcher |

Menus and lists scroll with the wheel / arrows (and a trackball-style wheel if the camera sends one).
In the file browser and Options, Right moves to the fixed action column and Left returns to
the list or the last selected setting. Up/Down moves within the focused column.
The watching screen keeps **Stop watching** in its fixed action column; it is also available
from Options while watching. After stopping, the file browser and film selection are available.
Open **View photos** from the file browser or **View developed photos** from the watching screen. The viewer shows DRK JPEGs
in DCIM and its immediate subfolders, newest first; use the wheel or arrow keys to browse and
Delete/Back to return. Reopen the viewer to refresh its list. Previews are downsampled and do not
alter the saved photographs. Files without a JPEG end marker are reported as incomplete; that
marker alone does not guarantee that a photo is undamaged.
In Options, the wheel or Up/Down selects an item, Centre enters a slider (shown in green) so the
wheel/Left/Right changes its value, Centre again leaves it. "Full resolution" can be turned on
for larger output with greater processing and memory demands. Settings are remembered separately for each film. Grain and
halation sliders show actual strength (0 is off); contrast and saturation show 50 for neutral
and 100 for twice neutral. Black-and-white films remain black and white regardless of saturation.
H-Tone and S-Tone are adjustments neutral at 50; the detail control is neutral at 50, with
chroma denoise below and sharpening above. Each film starts with its own defaults and retains
its slider adjustments when switching films or restarting. When a film's profile is recalibrated,
its slider values reset to the new defaults; other films' settings are unaffected. The first
update to this version resets all previously saved film sliders to their current defaults.
Highlight Rolloff is separate from H-Tone: 0 disables the shoulder, and higher values
compress bright tones more strongly. Each built-in film has an initial value and remembers
its own adjustment. It cannot recover highlight detail already clipped in the camera JPEG;
these initial film-specific values are starting points, not calibrated film measurements.

**Link to camera settings** is on by default when no preference has been saved. A previously
saved choice, including off, is preserved. Loading a built-in film applies its mapping;
checking the box manually also applies it immediately:

| Film | Creative Style | White balance |
|---|---|---|
| Gold 200 | Standard | 5600 K |
| ColorPlus 200 | Standard | 5500 K |
| Portra 400 | Portrait | 5500 K |
| Vista 100 | Neutral | 5600 K |
| 800T | Neutral | 4000 K |
| T-Max 400 | B&W | Auto |

These are subjective, uncalibrated starting points, not exact film matches. Fixed white balance
depends strongly on lighting and can produce a pronounced color cast, especially indoors.
The link also clears Picture Effect and sets camera contrast, saturation and sharpness to neutral.
It does not reset existing camera white-balance fine adjustments. Camera settings can be changed
manually; stopping the watcher and loading the film again reapplies the mapping. Darkroom's
processing is unchanged, but it works on the camera JPEG and therefore its result reflects the
camera settings. Exposure, focus, file quality and RAW files are unchanged.
The experimental link is restricted to Sony ILCE-7 firmware 3.20; custom film files are not
supported. A camera can refuse a setting or fail partway through; Darkroom attempts to restore
the previous settings and reports failures, but cannot guarantee restoration after a power loss.
The Neutral and Portrait style values and the new temperatures have not been verified on the
ILCE-7 by this project. A successful store readback does not guarantee that the camera applies a
setting. Check the camera menus and test before using it for important photos.
When adding a built-in film, choose and test a restrained camera mapping in `CameraLink.java`,
update the table and tests, and use B&W only for monochrome films. Unmapped films fail closed;
card-supplied custom films cannot write camera settings. Creative Style byte values are documented
in [Recipe Lab](https://github.com/voxivoid/recipe-lab-sony-pmca/blob/main/src/com/voxivoid/recipelab/Recipes.java);
model-specific support still requires verification.
The 800T-inspired stock is a cool-toned starting point for night and mixed-light scenes.
Its halation slider controls the app's approximate warm glow around bright lights; camera
white balance and the scene's lighting still affect the result.
If a camera key does nothing, its code is shown briefly on screen ("Key N").

While watching, new JPEGs in DCIM (and its sub-folders) are queued and developed one at a time into an 8.3
name (`DRK` + last 5 characters of the original name + `.JPG`) next to the original, because the
camera's card rejects long file names. If the direct file API fails, MediaStore is tried. Incomplete
output is removed on failure. Files already on the card at start are ignored.
The watcher can develop while minimized. When it detects a new or changing JPEG, it interrupts
the current attempt at a processing boundary, discards the incomplete output and restarts it
after all observed files have stabilized and the card has been quiet for 15 seconds. A new
photo restarts the delay. Polling is every three seconds: a photo may be captured before the
watcher notices, and a decode or other operation already underway may take time to stop.
Neither delay nor interruption guarantees the camera has cooled or freed its resources.
Manual development also runs in the background and monitors new or changing JPEGs; it restarts
the current photo after the same quiet period without adding newly captured photos to the manual
batch. Manual batches survive activity recreation while the app process remains alive, but are
not journaled and cannot automatically resume after the app process or camera stops.
Film selection is locked for the whole watch session, including
between photos; finish pending photos and stop watching before changing film or using the manual
file browser. Stopping before photos finish leaves them in the pending journal for a later watch.
Developed JPEGs contain a JPEG comment with the film ID, profile revision, slider values and
output dimensions; an image metadata viewer that supports JPEG comments can read it. Other
original metadata is not copied.
Unreadable subfolders are logged rather than shown on the waiting screen. If DCIM itself
remains unreadable for 30 seconds, the app displays a storage warning.
Developing each photo includes three one-second pauses between image strips, around the
quarter, half and three-quarter marks. These reduce continuous CPU activity but do not free
the processing buffers or guarantee that the camera will cool down.
Darkroom pauses for 15 seconds between photos and retries a failed write up to twice,
ten seconds apart. A failed photo is reported on the watching screen.
When a watched attempt is interrupted unexpectedly, automatic development is blocked on the
next start. The report shows the photo, film, resolution, last recorded stage and approximate
Java, native and system memory. Photograph the report before acknowledging it; acknowledgement
stops watching without retrying. Pending photos remain and starting watching again may retry
them. A caught out-of-memory error or unexpected application error also stops watching for
safety. The report is not a crash diagnosis: memory is sampled periodically, and a camera
restart may occur when no attempt is active. Android logs may contain more information.
New watch jobs are recorded in app-private storage before processing. If the app or camera is
interrupted during an attempt, review and acknowledge the safety report before restarting
watching; recorded photos are then eligible for retry when their source files are available.
If a previous output exists, Darkroom keeps it and writes recovery to a different 8.3 DRK name;
an interrupted image may therefore remain in the viewer. Jobs saved by older versions cannot be
recovered this way. Removing app data also removes the pending-job journal.
While watching, including when minimized and idle, Darkroom requests a partial CPU wake lock.
Stop watching or exit the app to release it and conserve battery. The screen may still turn off,
and camera-specific power saving may override Android's wake lock. Manual development holds a
wake lock only while processing.

While a queued batch is active, the busy screen shows the current photo number and percentage.
It remains visible between photos and clears when the queue has finished. Other navigation is
blocked while the busy screen is active. Press Delete once to minimize (after a short double-press window), or
twice quickly to choose Exit or Resume. Exit cancels manual work and stops the watcher; watched
photos remain in the pending journal. New watched photos can increase the batch total.
For watched photos, the busy screen also shows whether Darkroom is developing, waiting for camera
activity to settle, pausing between photos, or retrying after an error.

## Custom films
The app loads built-in `.film` files and also looks for files ending in lowercase `.film` in
`Darkroom/films` under the external-storage root. For example, copy a text file named
`myfilm.film` into that folder using a computer or card reader. The file name before `.film`
is the film ID; a card file with the same ID as a built-in replaces it. The built-in IDs are
`gold200`, `tmax400`, `portra400`, `cine800t`, `colorplus200`, and `vista100`.

For example:

```properties
name=My Film
description=Warm and soft
logo=M
accent=E0A030
order=10
profileRevision=1
contrast=0.95
highlightRolloff=20
black=0.03
white=0.98
sat=1.05
gammaR=0.96
gammaG=1.00
gammaB=1.06
grain=0.35
grainSize=1
halation=0.30
```

`contrast` and `sat` control contrast and saturation (1 is neutral), `black` and `white`
set the output tone range, and channel gamma values below 1 brighten that channel.
`highlightRolloff` is an integer from 0 to 100, defaulting to 0 for older custom films.
`grain` and `halation` set the stock's base effect strengths; their initial slider values are
the respective strengths multiplied by 50 and 10, rounded and clamped to 0–100.
Set `bw=true` for black and white.
`profileRevision` is a positive integer (default 1). Increase it when recalibrating a film
to reset that film's saved sliders to its new defaults. Changing other properties without
increasing it preserves saved sliders. The files are read when the app process starts
and cached: restart the camera after changing files to ensure they reload. Invalid files
may be skipped without an on-screen error.

Optionally set `artwork` to a built-in film ID to reuse its card illustration. Missing or
unrecognized artwork uses the `logo` text badge instead.

Custom films on this Sony camera have not yet been verified. In particular, its card interface
has rejected some long filenames; the required four-character `.film` extension and folder
access need testing. Do not remove the built-in films while experimenting.

## Build
Build the camera interface first using Android NDK r16b. For example, on Windows from the
repository root (replace the NDK path with your installation):

```powershell
& "C:\Android\Sdk\ndk\16.1.4479499\ndk-build.cmd" NDK_PROJECT_PATH=. APP_BUILD_SCRIPT=app\src\main\jni\Android.mk NDK_APPLICATION_MK=app\src\main\jni\Application.mk NDK_LIBS_OUT=app\src\main\jniLibs NDK_OUT=build\camera-ndk
```

Then open the repository root in Android Studio, or build with JDK 17 and Gradle 7.5.1:

```sh
gradle assembleDebug
```

The Android SDK must include platform 33 (Android Gradle Plugin 7.4.2). The native interface
is built for legacy `armeabi` using API 14 headers; it is loaded only when the camera link is
enabled. GitHub Actions builds it before Gradle.

## Install on camera
Sony-PMCA-RE (github.com/ma1co/Sony-PMCA-RE), needs a computer. Check your model is supported.

License: GPL-2.0-or-later. See LICENSE for the GPL version 2 text.