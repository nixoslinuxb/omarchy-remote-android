## Mirror fixes: control, speed and camera

- **Control works again after the computer's service restarts**: the phone now
  re-reports whether its accessibility service is on whenever the computer's
  view differs (previously only on change, so a plugin restart left control
  disabled until the service was toggled by hand). The plugin reports each
  phone's own flag.
- **Mirror started/switched from the background**: the capture source is now
  driven by the polling loop, so pressing the camera/screen switch in the
  mirror window works even when Omarchy Remote is not in the foreground (it
  used to need the activity to recompose).
- **Camera mirror fixed**: the encoder's input surface is created before
  `start()` (as MediaCodec requires); before, the surface path was refused and
  every camera mirror fell back to a YUV copy with a mismatched chroma layout,
  which showed as a striped, colour-shifted picture. The YUV fallback now asks
  the encoder for a concrete colour format and feeds I420/NV12 or the codec's
  own input image accordingly.
- **Faster screen mirror**: screen capture is capped at 1600 px on the long edge
  with matching density, so the hardware encoder holds the requested frame
  rate instead of dropping to ~28 fps on a full 1220×2712 capture.

### Install

```bash
adb install -r org.omarchyremote-1.1.39.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.54 or newer.
