# plaayoo — research & tech-stack decision

_Researched December 2026._

## 1. What the reference players actually do

| Player | What we borrow | How it does it under the hood |
|---|---|---|
| **MX Player** | Folder-first library, list/grid, NEW badges, resume, HW/HW+/SW decoder switch, swipe gestures (seek / brightness / volume), pinch zoom, lock | Native Android UI. Hardware decoding through Android's `MediaCodec`, with its own FFmpeg-based software decoder as a fallback ("SW"), plus a separate custom-codec pack for audio such as AC3/DTS |
| **MovieBox-style players** | Fast start, smooth scrubbing, double-tap ±10 s, **press-and-hold for 2×** | ExoPlayer/Media3 on top of hardware `MediaCodec`, rendering to a `SurfaceView` |
| **VLC for Android** | "Plays everything": RMVB, WMV, old AVI/XviD, VOB, FLV, odd audio | `libVLC` (C) with FFmpeg's libavcodec, and `MediaCodec` for hardware decoding when it can |

**Takeaway:** none of these players gets its speed from the language its app is written in. The speed comes from:
1. **Hardware decoding** (`MediaCodec`) — the GPU/DSP decodes, not the CPU.
2. Drawing to a **`SurfaceView`** — the compositor shows the video directly, with no extra copy.
3. A **software fallback** (FFmpeg / libVLC) only for codecs the chip can't handle.
4. A lightweight, native UI that never blocks the main thread.

## 2. Tech stack options

| Option | Verdict | Why |
|---|---|---|
| **Rust** (core in Rust, JNI to the UI) | ❌ Not recommended | No mature Rust video engine on Android. Decoding is already done in C (FFmpeg, libVLC) or in hardware, so Rust adds a JNI layer and build complexity **without making playback faster**. Android has no Rust UI toolkit, so the UI would still need Kotlin. Rust would only make sense for a custom library indexer later, and even there the platform MediaStore is faster. |
| **Flutter** (+ media_kit/libmpv) | ⚠️ Possible, not ideal | Video goes through a texture bridge. Gestures, PiP, system brightness and volume, and "open with" intents all need platform channels. Workable, but there is an extra layer between the user's finger and the video. |
| **React Native** | ❌ | Same bridging problem as Flutter, and weaker for media. |
| **Kotlin + Jetpack Compose + Media3 ExoPlayer + FFmpeg + libVLC** | ✅ **Chosen** | The same building blocks the best Android players use. Zero bridges: hardware decoding, `SurfaceView`, PiP, gestures and intents are all first-class. |

## 3. The chosen architecture — "dual engine"

```
            ┌───────────────────────── Compose UI (gestures, controls, library) ─────────────────────────┐
            │                                   PlayerEngine interface                                   │
            ├───────────────────────────────────────────────┬──────────────────────────────────────────────┤
 Primary →  │ ExoEngine: Media3 ExoPlayer 1.9                │ VlcEngine: libVLC 3.7.8                       │ ← fallback
            │  • MediaCodec hardware decoding (H.264/HEVC/   │  • libavcodec: RMVB/RealVideo, WMV/VC-1,      │
            │    VP9/AV1/Dolby Vision where the chip can)    │    XviD/DivX, MPEG-2/VOB, FLV, …             │
            │  • Jellyfin FFmpeg audio decoder: AC3, E-AC3,  │  • VLC hardware or pure software decoding    │
            │    DTS, TrueHD, MP2, …                         │  • every subtitle format libVLC knows         │
            │  • SurfaceView, scrubbing mode for fast seeks  │                                              │
            └───────────────────────────────────────────────┴──────────────────────────────────────────────┘
```

* **Auto mode (default):** open with ExoPlayer (best battery, smoothest). Switch to libVLC at the same position when ExoPlayer:
  * reports a decoder or container error, or
  * finds a video or audio track it can't decode (ExoPlayer would otherwise play silently or show a black screen).
* Formats known to be unsupported by ExoPlayer (`.rmvb`, `.rm`, `.wmv`, `.asf`, …) go straight to libVLC.
* The user can force a decoder per video (like MX's HW / SW switch).

### Library versions (verified against Google Maven and Maven Central)
| Library | Version | Note |
|---|---|---|
| Media3 (ExoPlayer, UI) | 1.9.0 | Pinned to match the FFmpeg extension below (Media3 1.11.1 is the newest release) |
| `org.jellyfin.media3:media3-ffmpeg-decoder` | 1.9.0+1 | Prebuilt FFmpeg audio decoders for Media3 |
| `org.videolan.android:libvlc-all` | 3.7.8 | Latest stable (4.0 is still EAP) |
| Kotlin / AGP / Gradle | 2.2.20 / 8.13.0 / 8.14.3 | |
| Compose BOM | 2025.10.00 | Material 3 |
| Coil 3 | 3.3.0 | Thumbnails via `ContentResolver.loadThumbnail` (system-cached, fast) |

## 4. Performance tactics used
* `SurfaceView` (not `TextureView`): lowest latency, best battery, HDR-capable.
* ExoPlayer **scrubbing mode** while dragging, then an exact seek on release, for MovieBox-style fast scrubbing.
* Small start buffer for local files (playback starts after ~0.5 s of buffer).
* The library makes a single MediaStore query with a narrow projection, off the main thread, and reacts to a `ContentObserver`.
* Lazy lists with stable keys; thumbnails come from the system thumbnail cache and are kept in Coil's memory cache.
* R8 minification plus per-ABI APK splits, because libVLC and FFmpeg are about 20 MB of native code per ABI.

## 5. Feature checklist
- [x] Folder view and video view (list/grid, sort, search, NEW badges, watch progress)
- [x] Resume where you left off; "continue last video" button
- [x] Double-tap ±10 s (accumulates), press-and-hold 2×
- [x] Swipe to seek, left-side brightness, right-side volume, pinch to zoom
- [x] Aspect modes (fit/fill/crop/stretch), lock screen, rotate
- [x] Audio track and subtitle selection, external subtitle files, speed 0.25×–4×
- [x] HW (ExoPlayer) / VLC-HW / VLC-SW decoder switch with automatic fallback
- [x] Picture-in-picture, "Open with" from other apps, autoplay next in folder
- [ ] Later: background audio (MediaSession service), volume boost, A-B repeat, network streams, SMB/DLNA, equalizer
