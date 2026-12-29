## Lower-latency mirror

- **Bounded, non-blocking frame queue**: when the link falls behind, queued
  frames are dropped and the encoder is asked for a keyframe; P-frames are
  discarded until it arrives, so the picture recovers on the next frame instead
  of freezing. The encoder is never stalled by a slow link.
- **Low-latency encoder**: prefers a hardware encoder that advertises
  `FEATURE_LowLatency`, passes `KEY_OPERATING_RATE` / `KEY_LATENCY` hints,
  shortens the static-frame repeat interval, and honours keyframe requests
  from the viewer (used on stream start and after decoder errors).
- **Smaller upload batches** (~16 KiB) and an immediate keyframe request when
  an upload starts or reconnects.
- **Snappier accessibility input**: shorter tap and scroll gesture durations.
- Computer side (plugin 1.4.52 or newer) adds the keyframe requests, text
  coalescing and a latency HUD in the mirror window.

### Install

```bash
adb install -r org.omarchyremote-1.1.38.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.52 or newer.
