<div align="center">

# Replayer

A gesture-driven video player for Android.

<a href="https://github.com/prateekkumaroriginal/replayer/releases/latest/download/Replayer.apk"><img src="docs/download.svg" width="460" alt="Download Replayer for Android"></a>

</div>

## Install

1. Tap the button above on your phone.
2. Open the downloaded `Replayer.apk`.
3. If Android asks, allow installs from your browser, then tap **Install**.

Replayer has been tested on an Android 15 emulator. If something misbehaves on your phone, please open an issue.

## Features

- **Gestures:** swipe to seek with a live picture, swipe up or down for brightness and volume (up to 200%), pinch to zoom, double-tap to skip, hold for 2× speed
- **Subtitles:** SRT, VTT, ASS/SSA and TTML files or tracks inside the video, plus picture tracks (PGS, VobSub, DVB), all with adjustable timing, size, height and colour
- **Sound:** plays Dolby Digital, Dolby Digital Plus, TrueHD and DTS even when the phone can't decode them; equalizer and bass boost
- **Playback:** resume, auto-next, background play, floating window, screen lock, A–B repeat, 0.25× to 4× speed, sleep timer, hardware or software video decoding
- **Library:** folders, search (everywhere or within a folder), sorting, watch history, rename and delete, hold and slide to select several, hide incomplete or damaged videos
- **Look:** light and dark themes with eight accent colors
- **Links:** plays direct video files, HLS, DASH and RTSP addresses

## Build it yourself

    ./gradlew :app:assembleRelease        # app/build/outputs/apk/release/app-release.apk
    ./gradlew :app:testDebugUnitTest

Needs JDK 17, Android SDK 37, NDK 28.2.13676358 and CMake 3.22.1.
The release build is signed with the local debug key. Use your own keystore for your own releases.

- `app/src/main/java/app/replayer/player/data`: settings, watch history, the video library, thumbnails
- `app/src/main/java/app/replayer/player/playback`: the shared player, background service, subtitles, audio effects
- `app/src/main/java/app/replayer/player/ui`: library and settings screens, with the player and its gestures in `ui/player`
- `decoder-ffmpeg`: the bundled audio decoders

## Third-party code

`decoder-ffmpeg` contains the FFmpeg extension from [Media3](https://github.com/androidx/media) (Apache 2.0) and static
libraries built from [FFmpeg `573f2b81ebd9`](https://github.com/FFmpeg/FFmpeg/tree/573f2b81ebd97da81def2ba762e81b0328547004) (`release/6.0`), used unmodified under the
[LGPL 2.1 or later](decoder-ffmpeg/COPYING.LGPLv2.1), with no GPL or non-free parts.
[`build_ffmpeg.sh`](decoder-ffmpeg/build_ffmpeg.sh) rebuilds those libraries from source.
Some audio formats may need patent licences in some countries.
