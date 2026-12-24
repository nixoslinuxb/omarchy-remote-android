## Game FPS from rusthud

- The game second screen now gets its FPS from **rusthud** (the Rust game
  overlay) instead of MangoHud. The computer's service reads rusthud's shared
  frame ring for the running game window's process tree.
- When FPS is unavailable and rusthud is not installed, the card now says
  "Install rusthud for game FPS".

### Install

```bash
adb install -r org.omarchyremote-1.1.20.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.36.
