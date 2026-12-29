## Camera mirror upright; window keeps the phone's shape

- **Camera orientation**: the phone now reports its camera sensor orientation
  (back camera: 90° on a portrait phone) and whether the camera is front-facing
  (mirrored); the computer rotates/flips the camera picture upright.
- **Window size on source switch**: the mirror window is sized from the stream
  that is actually active — pressing Screen while in Camera no longer opens a
  square/large window from the old camera geometry.
- Requires plugin 1.4.55 or newer.

### Install

```bash
adb install -r org.omarchyremote-1.1.40.apk
```

Android 16 (API 36). Signed with the project release key.
