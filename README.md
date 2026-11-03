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
| Down | Swipe down | Options (colour denoise, grain, halation, strength) |
| Up | Swipe up | Pick existing files and develop them |
| MENU | | Load film, start watching and minimize |

While watching, shoot RAW. New files in DCIM (and its sub-folders) are developed one at a time into
`dark_NAME.jpg` next to the original. Files already on the card at start are ignored.
If a camera key does nothing, its code appears at the bottom of the home screen ("unmapped key: N").

## Build
Open this repository directly in Android Studio (AGP 7.4.2, compileSdk 33, minSdk 10). The native build requires Android NDK
25.2.9519653 and CMake 3.22.1; LibRaw 0.21.4 is downloaded at a pinned source revision during the build.
The native decoder is built for 32-bit ARM, and LibRaw's LGPL/CDDL license texts are included in app assets.
The GitHub Actions workflow builds directly from the checked-in project files and installs the required native tools.

## Install on camera
Sony-PMCA-RE (github.com/ma1co/Sony-PMCA-RE), needs a computer. Check your model is supported.

License: GPLv3 or later.
