## Live video follows the window

- **Fullscreen keeps the live video**: when the approved window goes fullscreen
  (or moves / resizes) on the computer, the capture restarts at the new size
  and the phone reconnects to the fresh stream instead of dropping back to the
  cover photo.
- **Pause instead of black**: when the window is hidden, covered or on another
  workspace the computer pauses the capture; the phone shows "Live view paused"
  (in the media card and in fullscreen) and resumes by itself when the window
  is visible again.
- The live stream retries quietly while the computer restarts the capture, and
  still returns to the artwork when the session really ends or is denied.

### Install

```bash
adb install -r org.omarchyremote-1.1.14.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.23.
