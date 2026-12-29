<div align="center">

<a href="https://arbuz181pl.github.io/Compressly/"><img src="docs/media/banner.png" alt="Compressly, the video editor with a size limit"></a>

# Compressly

**A video editor for Android that also makes your files small enough to send.**<br>
Completely free. No ads. Open source.

[![Downloads](https://img.shields.io/github/downloads/arbuz181pl/Compressly/total?style=for-the-badge&label=downloads&color=ff6b57&labelColor=2a1640)](https://github.com/arbuz181pl/Compressly/releases)
[![License](https://img.shields.io/badge/license-GPL--3.0-ffd02e?style=for-the-badge&labelColor=2a1640)](LICENSE)
[![Android](https://img.shields.io/badge/Android-8%20or%20newer-8ed8ff?style=for-the-badge&labelColor=2a1640)](https://github.com/arbuz181pl/Compressly/releases)

[**Download the app**](https://github.com/arbuz181pl/Compressly/releases) · [**Windows version**](https://github.com/arbuz181pl/Compressly/releases/tag/windows-v1.3.0) · [**Try the editor in your browser**](https://arbuz181pl.github.io/Compressly/) · [**Watch the demo**](https://arbuz181pl.github.io/Compressly/#app)

</div>

<br>

<div align="center">
<a href="https://arbuz181pl.github.io/Compressly/#app"><img src="docs/media/demo.jpg" width="640" alt="A frame from the demo clip: the mascot enjoys the slow motion"></a>
</div>

## What it looks like

| Start | Edit | Slow motion |
|:-:|:-:|:-:|
| <img src="docs/media/home.png" width="250" alt="Home screen with saved edits"> | <img src="docs/media/studio.png" width="250" alt="Timeline with clips, text and music"> | <img src="docs/media/speed.png" width="250" alt="Speed panel with slow-mo here"> |
| **Stickers** | **File type and size** | **Saved** |
| <img src="docs/media/stickers.png" width="250" alt="Sticker on the picture"> | <img src="docs/media/export.png" width="250" alt="Export with file types and size limits"> | <img src="docs/media/saved.png" width="250" alt="Finished video with the space saved"> |

## What it can do

| | |
|---|---|
| ✂️ **Cut and join** | Several clips on one timeline. Trim, split, reorder, duplicate, reverse, freeze a frame. |
| ⏱️ **Change the speed** | From 0.25× to 4×, slow motion at one moment, faster and faster, slower and slower. |
| 🎵 **Add sound** | From a file, from another video, or your own voice. Music can get quieter while someone speaks. |
| 💬 **Add text and stickers** | Colours, sizes, boxes and motion. Put another video or photo on top of the picture. |
| 🎨 **Change the look** | Colour looks, brightness, contrast, vignette, transitions and fades. |
| 📐 **Fit every platform** | 9:16, 4:5, 1:1 or 16:9, with black bars, a blurred background or a crop. |
| 📦 **Hit a size limit** | Pick 8, 10, 20, 25, 50 or 100 MB. The 20 MB choice is meant for Discord. |
| 🔁 **Change the file type** | MP4, MOV, MKV, WebM or GIF. Sound only as M4A, MP3 or WAV. |
| 🗂️ **Shrink many at once** | Pick a few videos and let them finish, also with the screen off. |
| ⚡ **Save big videos fast** | Large videos go through the video chip of your phone. |

Your original files stay as they are, and everything happens on your phone: the app does not even ask for internet access.
It speaks English, Polish, German, Spanish, French and Portuguese.

> [!TIP]
> The [website](https://arbuz181pl.github.io/Compressly/) has a smaller editor that runs in your browser. It has about half of the features. The Android app has all of them.
>
> The [Windows version](https://github.com/arbuz181pl/Compressly/releases/tag/windows-v1.3.0) is that smaller editor in its own window, plus speed, music and fades. It is one unsigned `.exe`, so Windows may warn you before the first start. [How it is built](windows/README.md).

<sub>Compressly is not affiliated with Discord.</sub>

---

# For developers

## Quick start

```bash
git clone https://github.com/arbuz181pl/Compressly.git
cd Compressly

# Point the build at your SDK
echo "sdk.dir=$ANDROID_HOME" > local.properties

./gradlew installDebug          # build + install on a connected device
./gradlew bundleRelease         # Play Store App Bundle
./gradlew testDebugUnitTest     # unit tests
```

**Requirements:** JDK 17+ and the Android SDK with **compileSdk 37**.

The release build is R8-minified and split by ABI, which takes the download from **~78 MB**
(the universal APK) down to **~35 MB** for a single device — the FFmpeg native libraries
dominate the size either way.

> [!NOTE]
> `local.properties` holds your local SDK path and is intentionally **not** committed.
> Android Studio generates it for you when you open the project.

---

## Continuous integration

Two workflows, both under `.github/workflows/`:

### `Verify build` — automatic

Runs on every push to `main` and on every pull request. It compiles the debug **and** release
variants, runs the unit tests, and fails on lint errors.

It never signs anything, but it **does** attach the APKs to a rolling GitHub release tagged
`ci-<commit>`, so a downloadable debug and unsigned-release APK exists for every commit
without anyone building locally. That debug APK is built with `-PoptimizedDebug`: same debug
key, but optimized like a release, because a debuggable build stutters in the editor.

> [!NOTE]
> Both workflows use the Android SDK that GitHub's runners already provide rather than
> `android-actions/setup-android`. That action was failing on the current runner image, and
> removing it also removes a dependency that changes without notice. AGP downloads the
> missing platform and build-tools revisions itself.

### `Build & release` — manual

**Actions -> Build & release -> Run workflow**, then type a version:

```
version_name : 1.2.0        <- required
version_code :              <- optional, derived if left blank
prerelease  : false         <- optional
```

It builds a **signed** APK and an App Bundle, stamps them with the version you typed
(`Compressly-1.2.0.apk`), verifies the APK really reports that version, and attaches both to a
GitHub release tagged `v1.2.0`.

`versionCode` must increase with every Play upload, so if you leave the field blank it is
derived from the version:

| You type | versionCode |
|---|---|
| `1.0.1` | `1000001` |
| `1.2.3` | `1002003` |
| `2.0.0` | `2000000` |

Pre-release versions like `1.0.1-beta` are accepted and derive from `1.0.1`.

> [!WARNING]
> The release workflow needs four repository secrets before it will run
> (`ANDROID_KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`).
> **Follow [`scripts/README.md`](scripts/README.md) to create them** — and back up the
> keystore, because losing it means you can never update the listing on Play.

---

## How it works

```
UI (Compose · Material 3 Expressive)
  ├── StudioViewModel ──────── EditProject    (the edit, plain data)
  └── CompresslyViewModel ──── JobRepository  (StateFlow, process-wide)
                                 │
                        CompressionService  (foreground · mediaProcessing)
                          1. stage input → cache      FFmpeg needs a seekable file
                          2. encode    → temp file
                          3. publish   → MediaStore · Movies/Compressly
                          └── FFmpegEngine ── FFmpegKit.executeWithArgumentsAsync
```

Decisions worth knowing about:

- **Large videos go through the phone's video chip** (`ChipEngine`, Media3 Transformer). On a Galaxy S26 Ultra a
  two-minute 4K test video took about 30 seconds instead of five and a half minutes with x264 `veryfast`. The chip works from a
  bitrate, so its files are larger than x264's, and videos that are already small still go to x264. So do
  studio edits that change more than the length, and anything the chip refuses.
- **For FFmpeg, sources are staged into the cache first.** SAF pipes are seek-hostile and accurate
  trimming needs seeking, so the extra copy buys reliable `-ss`.
- **Output goes to a temp file and is only inserted into MediaStore on success**, so a failed
  job never leaves a broken entry in the gallery.
- **Jobs run one at a time** — parallel x264 encodes fight over the same cores and finish
  slower overall.
- **Arguments are passed as a `String[]`,** not a shell string, so paths containing spaces
  or non-ASCII characters need no escaping.
- **Progress comes from FFmpegKit's statistics callback**, which reports the real output
  timestamp and encoding speed rather than being scraped out of the log.
- **Size estimates use a bits-per-pixel model** anchored on x264 measurements, so they track
  reality closely without encoding anything first.

### The FFmpeg command

A quick shrink is built by `FFmpegArgs`; a studio edit gets its filter graph from `ProjectArgs`.
A Balanced 720p shrink on the processor looks like this:

```bash
ffmpeg -hide_banner -nostdin -loglevel error -y \
  -ss <start> -i <input> -t <duration> \
  -map 0:v:0 -map 0:a:0? \
  -vf "scale='if(gt(iw,ih),-2,720)':'if(gt(iw,ih),720,-2)'" \
  -c:v libx264 -preset veryfast -crf 28 -profile:v high -level 4.1 -pix_fmt yuv420p \
  -c:a aac -b:a 128k -ac 2 -ar 44100 \
  -metadata:s:v:0 rotate=0 -movflags +faststart \
  <output>
```

---

## Tech stack

| Layer | Choice |
|---|---|
| Language | Kotlin 2.4 |
| UI | Jetpack Compose · Material 3 `1.5.0-beta01` (Expressive) |
| Video engine | FFmpegKit `8.1.9` — community maintained fork |
| Video chip | Media3 Transformer `1.11.1` |
| Preview | Media3 ExoPlayer |
| Background | Foreground service (`mediaProcessing`) + StateFlow queue |
| Storage | MediaStore |
| Build | AGP 9.4.1 · Gradle 9.8.1 · version catalog |

### Why a fork of FFmpegKit?

`com.arthenica:ffmpeg-kit-*` was **retired in April 2025**. It no longer targets current
Android SDKs and cannot satisfy Google's **16 KB memory page** requirement, mandatory for Play
Store updates since November 2025.

This project uses [`dev.ffmpegkit-maintained`](https://github.com/ffmpegkit-maintained/ffmpeg),
a community continuation that keeps the **exact same `com.arthenica.ffmpegkit` API** — only
the Gradle `groupId` changes.

### Website

The site is plain HTML, CSS and JavaScript in [`docs/`](docs), with no build step. Serve the folder with any static server to work on it.

---

## License

<div align="center">

**GPL-3.0** — see [LICENSE](LICENSE)

</div>

> [!WARNING]
> This is not a free choice. The `ffmpeg-kit-full-gpl` artifact bundles **x264 and x265**,
> which are GPL, and linking against them makes the combined work **GPL-3.0**.

Want a more permissive licence? Swap one line in
[`gradle/libs.versions.toml`](gradle/libs.versions.toml):

```diff
- ffmpeg-kit-full-gpl = { module = "dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl", version.ref = "ffmpegKit" }
+ ffmpeg-kit-full     = { module = "dev.ffmpegkit-maintained:ffmpeg-kit-full",     version.ref = "ffmpegKit" }
```

That build encodes through **MediaCodec hardware codecs** instead of x264/x265 and is
**LGPL-3.0** — smaller APK and faster on device, with fewer codec and tuning options.

---

## Credits

- [**FFmpeg**](https://ffmpeg.org) — the engine
- [**ffmpeg-kit-maintained**](https://github.com/ffmpegkit-maintained/ffmpeg) — maintained Android bindings
- [**Jetpack Media3**](https://developer.android.com/media/media3) — preview playback
- [**Mediabunny**](https://mediabunny.dev) — reads and writes video in the website editor (MPL-2.0)
- [**Fredoka**](https://github.com/hafontia/Fredoka-One) — the typeface (OFL)
- [**Material 3 Expressive**](https://m3.material.io) — design system

---

<div align="center">

**Found a bug?** Open an issue.
**Like it?** Star it.

Made with ☕ by [arbuz181pl](https://github.com/arbuz181pl)

</div>