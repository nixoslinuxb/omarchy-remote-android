## Hardware HEVC mirroring

Mirroring now uses the phone's hardware H.265 (HEVC) encoder instead of H.264.
At the same bandwidth HEVC looks noticeably sharper, and the hardware encoder
keeps the phone far cooler than the software path. Devices without an HEVC
encoder fall back to H.264 automatically.

The computer decodes on the GPU when ffmpeg has one (`cuda` on NVIDIA, `vaapi`
on AMD/Intel), so the window stays smooth without loading the CPU.

### Also in this release

- If mirror control is off, the app now says so in a notification that opens the
  accessibility settings, instead of silently ignoring the computer's clicks.

### Install

```bash
adb install -r org.omarchyremote-1.1.1.apk
```

Android 16 (API 36) is required.
