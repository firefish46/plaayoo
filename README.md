# plaayoo

A fast, offline video player for Android. It aims for MovieBox-style smooth playback and
gestures, an MX Player-style folder library, and VLC-level format support.

## Features

**Library (MX-style)**
- Every video on the device, grouped by folder. One MediaStore query, so no slow file walking.
- List or grid view. Sort by name (natural order: "Ep 2" comes before "Ep 10"), date, size or length.
- NEW badges, a watch-progress bar on each thumbnail, search, and a **Continue watching** row
  with your last 5 videos.
- A clean header (just the logo) with a tool row of animated outline icons: search, grid/list,
  sort, help and settings. **Help** explains every gesture and button.
- Long-press a video to play it (normal or VLC software decoder), share, rename, delete it or view details.
- Long-press a folder to hide it. Hidden folders can be shown again in Settings.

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

**Controls:** lock screen, fit / crop / stretch, picture-in-picture,
rotate (cycles fit video → auto-rotate → landscape → portrait, and is remembered),
previous / next in folder, auto-play next, speed 0.25× to 4×, resume where you left off.
plaayoo also appears in "Open with" for video files and links from other apps.

**Audio and subtitles**
- plaayoo remembers your audio and subtitle track for each video. The last audio language
  you picked becomes the default for other videos.
- Volume boost up to 200 %: swipe up past 100 % on the right side, or use the slider in
  the **⋮** menu.
- 5-band equalizer with presets.
- Subtitles: size, colour, an optional dark box behind the text, and a delay in 0.1 s steps.
- External SRT, ASS and VTT subtitle files, plus **online subtitle download** from
  OpenSubtitles.com. You need a free API key in Settings. Search uses the video's file
  hash, so exact matches show first. Subtitles you add come back when you reopen the video.

**More (⋮ menu)**
- **Background play:** audio keeps playing with the screen off or in another app, with
  notification, lock-screen and headset controls. Back still stops playback.
- **A-B repeat:** loop part of a video. The loop shows as markers on the seek bar.
- **Sleep timer:** 15, 30, 45 or 60 minutes, or the end of the current video.

**Glass theme** (Settings → Appearance): every popup and player overlay becomes translucent
frosted glass. On Android 12+, popups in the library also blur what's behind them.

**Network** (experimental: Settings → Experimental)
- Stream URLs: http(s), HLS (.m3u8), DASH (.mpd), RTSP, RTMP and others, with a list of
  recent streams.
- SMB shared folders and DLNA/UPnP media servers are found automatically on your Wi-Fi.
  You can also type a server address to browse it. Shares that need a login show a
  sign-in sheet; tick "Remember" to save the login on the device.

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
Chromecast, playlists and favourites, a gesture-settings screen, audio-delay adjustment,
and thumbnail previews while seeking.

## Licences
ExoPlayer/Media3 (Apache 2.0). libVLC (LGPL 2.1+) and FFmpeg (LGPL) are linked dynamically.
Publishing the app means meeting their LGPL obligations.
