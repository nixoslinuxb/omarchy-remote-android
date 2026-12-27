## Bar widgets on the phone

- New **Bar** button (grid icon) on the remote page opens the widgets that sit
  on the computer's Omarchy bar as native, animated pages: a glass list with an
  SVG icon, the widget's name and a live summary, and a page per widget when
  tapped.
- **Weather** (animated glyph, temperature, feels like, humidity, wind, next 24
  hours, 7-day range bars), **System** (CPU/GPU/RAM/disk rings, temperatures,
  uptime, host), **World clocks** (live seconds, day/night glyph, offset),
  **Clock** (seconds ring), **Workspaces** (tap to switch the computer),
  **Audio** (ring, slider, mute), **Network**, **Bluetooth**, **Power**,
  **Monitors**, **Keyboard layout** and **Updates**.
- Each page polls only its own data while open; the list refreshes while
  visible.

### Install

```bash
adb install -r org.omarchyremote-1.1.21.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.38 or newer (bar widgets API).
