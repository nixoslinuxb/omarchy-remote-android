## Presentation, desktop notifications, game clips and resumable files

- **Lock and presentation**: lock the computer, start presentation mode,
  previous / next slide, black screen and laser pointer from the phone.
- **Computer notifications**: recent desktop notifications shown under
  **COMPUTER** (dismissable); incoming calls forwarded to the computer with the
  phone's own Answer / Decline buttons.
- **Game clips**: the second screen's clip button saves the last 30 seconds to
  `~/Videos/Game Clips` (computer needs `gpu-screen-recorder`); the FPS card
  graphs the last ~90 seconds.
- **Resumable transfers**: files from the computer resume from where they
  stopped after a network drop and retry automatically, with a progress
  notification.

### Install

```bash
adb install -r org.omarchyremote-1.1.17.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.31.
