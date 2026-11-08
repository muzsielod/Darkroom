# Darkroom for Windows

The Windows app develops full-resolution JPEGs and supported camera RAW files into
new JPEGs. It uses the same `FilmLook`, film defaults and `.film` parser as the
camera app. The original files are never modified or overwritten.

## Use

Extract the complete `Darkroom-Windows.zip` folder and open `Darkroom\Darkroom.exe`.
No Java installation is required for the packaged app. Drag JPEG or RAW photos
onto the list, or use **Add photos**. Choose a film for each row, or select a
film and click **Apply to all**. Choose an existing output folder and click
**Develop**. Existing output names are preserved by adding a number.

The executable and window use the Darkroom camera icon. To create a shortcut
with that icon, run **Create desktop shortcut.cmd** in the extracted Darkroom
folder, then right-click the shortcut to pin it to Start or the taskbar. If you
previously pinned an older copy, unpin it and pin the new shortcut instead.
Windows may cache an older icon; signing out and back in can refresh it. Keep
the extracted app folder in place so the shortcut continues to work.

Select one or more photos using the same film and click **Film settings** to
adjust highlight tone, shadow tone, grain, detail, halation, contrast, saturation
and highlight rolloff. The dialog starts with the first selected photo's settings
and applies changes to every selected photo. Use Ctrl+A to select the whole batch.
Changing a photo's film or using **Apply to all** resets those photos to the
selected film's defaults. Settings are kept for the current queue, not saved
between app launches.

The included dcraw decoder handles Sony A7 ARW and many older RAW files; supported
file extensions are ARW, DNG, NEF, CR2 and RAF. Support depends on the camera and
the individual RAW encoding, and newer cameras and CR3 files are not guaranteed.
Failures are shown per file; they do not stop the remaining batch. The decoder uses
camera white balance and produces an 8-bit RGB image before Darkroom's film effect.
It decodes sensor data, not the embedded JPEG preview. RAW rendering differs from
the camera JPEG because demosaicing, white balance, tone and picture-style
processing differ. Desktop JPEG decoding, halation sampling, grain seed and JPEG
encoding can also differ from camera output.

JPEG EXIF orientation is applied to output pixels; RAW orientation is handled by
dcraw. Output is an sRGB JPEG and does not retain the input EXIF or other metadata.
The film ID is included in the output filename. Date imprint and camera settings
link are camera-app features and are not applied here.

## Share films with the camera

The built-in profiles are packaged directly from `app/src/main/assets/films`, not
maintained separately. Choose **Custom film folder** to load `.film` files from a
folder on the PC. A custom file with the same filename/ID as a built-in replaces it.
Copy the same `.film` file to `Darkroom/films` on the camera card to use it there.
Camera-specific white balance and Creative Style linking are not applied to PC
files. Film settings initially use each profile's defaults on the PC; saved
camera sliders are not transferred. Invalid profiles are reported rather than
silently skipped.

## Build on Windows

Use a Windows x64 JDK 17 with `jpackage`. Download these pinned archives:

- dcraw Windows binary: <https://github.com/ncruces/dcraw/releases/download/v9.28.9-win/dcraw-windows.zip>
- dcraw source: <https://github.com/ncruces/dcraw/archive/37c3179fba556dbc53b14ac171a2d70d47b3fa1f.zip>
- libjpeg-turbo source: <https://github.com/libjpeg-turbo/libjpeg-turbo/archive/refs/tags/3.0.3.zip>

Run `desktop\build.ps1 -Jdk <jdk-folder> -DecoderZip <dcraw.zip>
-DcrawSourceZip <dcraw-source.zip> -JpegSourceZip <libjpeg-source.zip>
-Output <new-output-folder>`. Optionally add `-RawSample <Sony-ILCE-7-ARW>` to
exercise a full-resolution RAW decode. The output folder must not already exist.
The build checks archive SHA-256 values, runs desktop tests, and produces a
portable app image and ZIP.

## Licenses

Darkroom is GPL-2.0-or-later; its source and license are included with the app.
The bundled dcraw Windows build is from ncruces/dcraw v9.28.9-win, commit
`37c3179fba556dbc53b14ac171a2d70d47b3fa1f`. Its GPL-2.0-or-later source and
license are included in `dcraw-source.zip`. Its bundled libjpeg-turbo 3.0.3
library and its notices and source are included in `libjpeg-turbo-source.zip`.
The bundled Java runtime includes its own legal notices in the runtime image.
