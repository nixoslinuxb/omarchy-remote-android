## Mirror: fast input, camera flip, adaptive quality, codec choice

- **Fast input (optional, needs adb/wireless debugging)**: the phone connects
  to a virtual HID mouse + keyboard helper on its loopback, giving relative
  mouse movement, all five buttons, hover, wheel and real HID key codes
  (modifiers, key repeat, shortcuts, games) instead of absolute taps.
  Accessibility input remains the default and fallback.
- **Camera flip**: the computer can switch the camera mirror between the back
  and front camera; the new stream starts upright (front camera mirrored).
- **Adaptive quality**: when the link cannot keep up (frame queue overflow three
  times in 10 s) the encoder steps fps/bitrate down by a third and restarts the
  stream with the new rate; after 30 s of calm it steps back up.
- **Codec choice**: `auto` (HEVC → AV1 → H.264, hardware first), `hevc`,
  `h264` or `av1` as requested by the computer.
- Requires plugin 1.4.57 or newer.

### Install

```bash
adb install -r org.omarchyremote-1.1.42.apk
```

Android 16 (API 36). Signed with the project release key.
