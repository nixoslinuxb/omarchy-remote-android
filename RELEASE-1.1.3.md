## The mirror stays live

Two separate bugs made the mirror show one picture and then stop:

- The window's decoder was started with `-fflags nobuffer`, which discards the
  opening access units while probing. Measured on a 240-frame clip that lost a
  quarter of the frames, and on a live stream it left the decoder without a
  reference to start from.
- On the phone, encoded frames were offered to a bounded queue and silently
  dropped when the upload fell behind. In H.265 a dropped frame is not a dropped
  picture: every later frame predicts from it, so the decoder gave up
  (`Could not find ref with POC n`) and the window froze.

The encoder now waits for room instead of dropping, and uploads are batched into
~64 KB writes so the socket keeps up. Verified on a phone over wireless adb:
7500+ frames decoded without a single error.

### Install

```bash
adb install -r org.omarchyremote-1.1.3.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

The companion plugin needs updating too: the window has to be pinned as a
Hyprland window rule (a runtime pin only works once the window is already
floating), and `hyprbars` must not draw a title bar over the phone frame.
