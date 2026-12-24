## Clip feedback on the game second screen

- Tapping the clip button while a game runs now shows **"Clip saved:
  Replay_….mp4"** (or the error) as a glass notice at the bottom of the second
  screen; before, the notice was only drawn on the remote page, so the save
  looked like nothing happened.
- While a clip is being written the button shows a saving state and ignores
  further taps, so a quick double tap no longer saves a short leftover clip.

### Install

```bash
adb install -r org.omarchyremote-1.1.18.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.33 or newer.
