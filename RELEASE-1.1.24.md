## Bar pages with real controls

- **Workspaces**: previous / next workspace buttons beside the tiles; tap a
  tile to switch the computer to it.
- **Bluetooth**: radio on/off and paired devices with connect / disconnect.
- **Network**: wired/wireless summary with IP, download and upload rates, ping
  to the gateway, saved wired and wireless connections (tap to activate),
  connected devices, Wi-Fi radio and nearby networks (tap to join; secured
  networks ask for the password).
- **Audio**: output devices list; tap to make one the default sink.
- **Updates**: start `omarchy-update` in a terminal on the computer, or check
  again.

### Install

```bash
adb install -r org.omarchyremote-1.1.24.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.39 or newer.
