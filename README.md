# Darkroom

Shoot RAW on an old Sony Android camera (A7, A5100 ...). Darkroom develops each new RAW on the
camera into `dark_NAME.jpg` with a film look. Slow on purpose.

**Status (Phase 2):** the film look includes colour-noise removal (chroma only, grain and detail kept,
edges protected), tone curve and colour per stock, halation glow and grain. JPEGs are developed at
their full dimensions in strips. ARW files use LibRaw for full-resolution sensor decoding, then the same
strip-based film-look and JPEG output pipeline. The native decoder uses LibRaw's linear demosaic to keep
processing load low; development can be slow, and full-resolution RAW decoding still needs substantial
memory. Devices below Android 4.1 use the embedded JPEG preview instead. Known gaps: no EXIF is copied,
and portrait orientation is not applied yet.

## Use
The home screen looks like the back of a film camera: a film-box card with the logo in the middle and the
name on a label strip below. Every film in `FilmStock.defaults()` is one slide, in an endless loop.

| Navigation wheel (camera) | Touch (phone/tablet) | Action |
|---|---|---|
| Right / Left | Swipe left / right | Next / previous film |
| Centre (OK) | Tap | Load film and start watching |
| Down | Swipe down | Options (H-Tone, S-Tone, grain, detail, halation) |
| Up | Swipe up | Pick existing files and develop them |
| MENU | | Start watching and minimize from home; focus watch actions while watching |

In Options, use the camera dial's up/down controls to select a setting and left/right to adjust it;
press centre on the JPEG checkbox to toggle it or on Start to begin watching. H-Tone and S-Tone are
neutral at 50, moving lower to darken and higher to brighten their tonal range; the detail control is
balanced at 50, with chroma denoise below 50 and sharpening above 50. Grain uses each stock's grain
profile. Halation is off by default.

While watching, shoot RAW. New files in DCIM (and its sub-folders) are developed one at a time into
`dark_NAME.jpg` next to the original. When available, temporary files are staged in the
external-storage app cache on the camera's card. Embedded previews are read directly from the RAW
file, without staging another copy. If Android's direct file API cannot create the JPEG, Darkroom
also tries the Android MediaStore provider at the same final path. Incomplete output is removed on
failure. Temporary files use storage, not RAM or swap.
In the existing-photo browser, navigate to the photo folder and choose **Test write access here**
to test direct file creation and the MediaStore output fallback independently. The direct test writes
a tiny temporary file; the MediaStore test writes a valid 1x1 JPEG with `image/jpeg` metadata. Both
remove their output without processing a RAW image.
Use the dial or arrow
keys to focus Minimize, Stop watching, or Exit app; press centre/Enter to activate. Exit app stops
the watcher as well as closing the screen. Files already on the card at start are ignored.
If a camera key does nothing, its code appears at the bottom of the home screen ("unmapped key: N").

## Build
Open this repository root directly in Android Studio, or build from a terminal with JDK 17 and Gradle 7.5.1:

```sh
gradle assembleDebug
```

The Android SDK must include platform 33. The build uses Android Gradle Plugin 7.4.2, NDK 25.2.9519653,
and CMake 3.22.1; Gradle installs the SDK build tools it needs. CMake downloads LibRaw 0.21.4 at a pinned
source revision, so the first build needs network access. The native decoder is built for 32-bit ARM.
LibRaw is dual-licensed under LGPL-2.1 or CDDL-1.0; this project uses the LGPL-2.1 option, which can be
combined with GPL-2.0. Its distribution must still meet applicable LGPL requirements. Both upstream
license texts are included in app assets. GitHub Actions builds this same project root with the same JDK,
Gradle, NDK, and CMake versions. For Android versions before API 24, LibRaw uses the
legacy 32-bit file-seek functions, so input files must be smaller than 2 GiB.

## Install on camera
Sony-PMCA-RE (github.com/ma1co/Sony-PMCA-RE), needs a computer. Check your model is supported.

License: GPL-2.0-only. Third-party components retain their own licenses; see
`app/src/main/assets/third_party/`.
