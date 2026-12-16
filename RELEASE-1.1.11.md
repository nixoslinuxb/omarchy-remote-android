## Fullscreen live video

- The live video on the media page now has a **fullscreen icon in its
  bottom-right corner**. Tapping it opens the player window full screen in
  landscape.
- In full screen, tapping the picture toggles a **liquid-glass media control
  overlay**: exit full screen and title at the top, and a frosted panel at the
  bottom with the title, seek bar, previous / play-pause / next and volume
  buttons (long-press a volume button to mute). The controls fade out after
  four seconds while the video plays and come back on a tap; the screen stays
  awake while full screen is open.
- Back or the exit button returns to the portrait media page; the live stream
  keeps running through the switch without reconnecting.

### Install

```bash
adb install -r org.omarchyremote-1.1.11.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Works with plugin 1.4.18 or newer.
