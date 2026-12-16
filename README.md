# plaayoo

A fast, offline video player for Android. It aims for MovieBox-style smooth playback and
gestures, an MX Player-style folder library, and VLC-level format support.

## Features

**Library (MX-style)**
- Every video on the device, grouped by folder. One MediaStore query, so no slow file walking.
- List or grid view. Sort by name (natural order: "Ep 2" comes before "Ep 10"), date, size or length.
- NEW badges, a watch-progress bar on each thumbnail, search, and a "continue last video" button.
- Long-press a video for: play, play with the VLC software decoder, share, details.

**Player gestures**
| Gesture | Action |
|---|---|
| Double-tap left / right | Seek −10 s / +10 s. Keep tapping to add more. |
| Double-tap centre | Play / pause |
| **Press and hold** | **2× speed while held** (1.5× / 2× / 3× in Settings) |
| Swipe horizontally | Scrub with a live preview |
| Swipe vertically, left half | Brightness |
| Swipe vertically, right half | Volume |
| Pinch | Zoom 50 % to 400 %, pan while zoomed |

**Controls:** lock screen, fit / crop / stretch, rotate, picture-in-picture,
previous / next in folder, auto-play next, speed 0.25× to 4×, audio track picker,
subtitle picker plus external SRT / ASS / VTT files, resume where you left off.
plaayoo also appears in "Open with" for video files from other apps.

## Engine: why it plays everything

| Engine | Used for |
|---|---|
| **ExoPlayer (Media3) + hardware MediaCodec** | Default. H.264, HEVC, VP9 and AV1 decoded by the phone's chip. Smoothest playback, least battery. |
| **FFmpeg audio extension** | AC3, E-AC3, DTS, TrueHD, MP2 and other audio codecs phones don't ship with |
| **libVLC** | RMVB/RealVideo, WMV/VC-1, XviD/DivX AVI, MPEG-2/VOB, FLV, and anything else |

In **Auto** mode a file opens in ExoPlayer. If ExoPlayer reports an error, or finds a video
or audio track it can't decode, plaayoo reopens the file in VLC at the same position. The
**HW** badge in the player switches decoders by hand, like MX Player's HW / SW switch.

Why Kotlin rather than Rust or Flutter: see [docs/RESEARCH.md](docs/RESEARCH.md).

## Build

Requirements: JDK 17+ and the Android SDK (platform 36). Point `local.properties` at the SDK
(`sdk.dir=…`).

```bash
./gradlew assembleRelease      # APKs in app/build/outputs/apk/release/
./gradlew testDebugUnitTest
```

One APK is built per CPU architecture. Most phones want `app-arm64-v8a-release.apk`
(~26 MB); `app-universal-release.apk` (~94 MB) works everywhere.
Every push also builds the APKs on GitHub Actions. Download them from the run's **Artifacts**.

> The release build is signed with the debug key so it installs for testing. CI runners
> generate their own debug key, so to install an APK from a different machine, uninstall
> the old one first. Use a real keystore before publishing.

## Project layout

```
app/src/main/java/com/plaayoo/app/
├── data/        MediaStore index, settings, resume positions, thumbnail loader
├── ui/library/  folders, videos, search, settings screens
└── player/      PlayerEngine (Exo / VLC), controller with fallback, gesture UI
```

## Roadmap
Background audio playback (MediaSession service), volume boost above 100 %, A-B repeat,
equalizer, network streams and SMB/DLNA, a hidden-folders list, and deleting or renaming files.

## Licences
ExoPlayer/Media3 (Apache 2.0). libVLC (LGPL 2.1+) and FFmpeg (LGPL) are linked dynamically.
Publishing the app means meeting their LGPL obligations.
