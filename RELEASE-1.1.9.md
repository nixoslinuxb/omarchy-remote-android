## Watch the playing video on the media page

When the media page is open and something is playing, the cover area now shows
the **live video of the player's window** on the computer instead of the still
artwork.

- The computer captures the window currently showing the selected player (the
  browser window with the playing video, or the native player) with
  `gpu-screen-recorder` and sends H.264 with access-unit delimiters plus the
  player application's AAC audio.
- The phone decodes the H.264 straight onto a SurfaceView with the hardware
  decoder and plays the AAC through AudioTrack; the picture is letterboxed to
  the window's shape inside the media card.
- Leaving the media page, backgrounding the app, or pausing the video ends the
  stream and the cover comes back. If nothing is playing or the player window is
  not visible on the computer, the cover simply stays.

### Install

```bash
adb install -r org.omarchyremote-1.1.9.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.15 (`gpu-screen-recorder` and `ffmpeg` on the computer; the
service keeps one long-lived TLS identity now, so paired phones stay paired
across service restarts and reboots).
