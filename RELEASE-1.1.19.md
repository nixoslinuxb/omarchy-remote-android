## Screenshots from the phone

- New screenshot button on the remote page and on the game second screen:
  the computer captures its screen to `~/Pictures/Screenshots/` and sends the
  PNG to the phone, where it arrives in `Downloads/OmarchyRemote/` with a
  "File received" notification. The phone shows "Screenshot saved: …".

### Install

```bash
adb install -r org.omarchyremote-1.1.19.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.34.
