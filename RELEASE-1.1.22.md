## Keep the screen on while the remote is open

- The phone's system screen timeout no longer locks the device while a paired
  remote is open and connected: the activity holds `keepScreenOn`, so live
  pages (bar widgets, game second screen, live player) stay visible without a
  touch. The flag is cleared when the app leaves the foreground; the normal
  timeout applies everywhere else.

### Install

```bash
adb install -r org.omarchyremote-1.1.22.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.38 or newer for the Bar page (1.4.36+ for the rest).
