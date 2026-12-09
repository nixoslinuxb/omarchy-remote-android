## Screen mirror without scrcpy

The mirror no longer needs scrcpy, adb, or a USB cable. When the computer opens
its mirror window, the phone asks once for Android's screen-capture consent and
then streams its own screen over the same paired, certificate-pinned connection
used for everything else. The computer draws it in a normal window.

**Controlling it** — clicking taps, dragging swipes, the scroll wheel scrolls,
and typing goes to the focused field. That needs the app's accessibility service,
which Android requires the user to switch on; the app shows a card with a button
that opens the right Settings page. Without it the mirror is view-only.

Stopping from the phone's notification ("Stop") closes the window on the computer,
and closing the window on the computer stops the capture on the phone.

### Also in this release

- Sending several files at once from the picker, with a "Sent n of m" counter.

### Install

```bash
adb install -r org.omarchyremote-1.1.0.apk
```

Android 16 (API 36) is required. This build is signed with the project release
key, so it installs over an existing 1.0.x and keeps the pairing. The APK from
F-Droid is signed with F-Droid's key, so switching between the two requires
uninstalling (and re-pairing).

### Computer side

The companion plugin must be up to date: the mirror window is a small GTK4
process that the service spawns, and it needs `ffmpeg` on the computer. Pull the
plugin repo and restart the bar widget's service once.
