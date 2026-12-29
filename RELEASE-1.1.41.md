## Mirror recovery: a frozen picture after Camera -> Screen

- **Self-healing keyframe recovery**: when the encoder falls behind (or a new
  upload starts), the phone drops stale frames and waits for a keyframe. If the
  hardware encoder ignores the sync-frame request, the encoder is rebuilt after
  2.5 s, which always starts a fresh IDR — the picture resumes instead of
  staying frozen while input keeps working.
- **Clean upload start**: each upload (new viewer, reconnect) discards frames
  queued for the previous viewer and requests an IDR immediately.
- Requires plugin 1.4.56 or newer (which also clears stale capture headers on a
  source switch and requests a keyframe when a viewer connects).

### Install

```bash
adb install -r org.omarchyremote-1.1.41.apk
```

Android 16 (API 36). Signed with the project release key.
