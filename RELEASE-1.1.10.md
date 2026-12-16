## Watch together, sound only on headphones

- **Several phones at once**: the live video of the computer's player window now
  reaches every phone that has its media page open at the same time. The
  computer captures and encodes the window once and fans the same stream out to
  all subscribing phones; one phone leaving (or falling behind) does not
  interrupt the others.
- **Sound only with headphones**: the phone plays the live audio only while
  wired, Bluetooth or USB headphones are connected. With no headphones the
  live view stays silent; plugging headphones in starts the sound, unplugging
  them stops it immediately.

### Install

```bash
adb install -r org.omarchyremote-1.1.10.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.17 (multi-phone live stream with per-phone queues and
SPS/PPS repeated before every keyframe for late joiners).
