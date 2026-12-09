## Sending several files at once

The file picker used to hand back only a single document, so a multi-selection in
the system picker silently dropped everything but the first file. Now every
picked file is sent, in the order you picked them, with a live "Sent n of m"
counter. If one transfer fails the batch stops and the notice says how many
arrived, instead of pretending the whole selection went through.

Everything else is unchanged from 1.0.1.

### Install

```bash
adb install -r org.omarchyremote-1.0.2.apk
```

Android 16 (API 36) is required. The phone and the computer must be on the same
Wi-Fi network, with the `omarchy-remote` service running on the computer.

This build is signed with the project release key, so it installs over an
existing 1.0.x without losing the pairing. The APK from F-Droid is signed with
F-Droid's key, so if you install this one first you cannot later switch to the
F-Droid build without uninstalling (and re-pairing).
