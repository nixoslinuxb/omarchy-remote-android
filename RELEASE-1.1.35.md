## Split bar pages, workspace counters, named app tiles, "More" row

- **Code structure**: the bar screen is split into one file per page
  (`BarWeatherPage`, `BarSystemPage`, `BarWorkspacesPage`, `BarAudioPage`,
  `BarNetworkPage`, `BarBluetoothPage`, `BarPowerPage`, `BarMonitorPage`,
  `BarAgentsPage`, `BarKeyboardPage`, `BarUpdatesPage`, `BarAppsPage`,
  `BarExtrasPage`) with shared composables kept internal.
- **Workspaces**: a header counter shows spaces and apps; each numbered tab
  shows its app count, computed from the open-window list when an older
  computer service omits it.
- **Apps**: every tile now shows the app's name under its icon; long-press
  shows the full name and description instead of launching.
- **Keyboard**: the detail page uses `imePadding` so focused fields stay above
  the keyboard.
- **Bar list**: rarely used widgets (Tray, Indicators, Shure MV7+, Elsewhen,
  keyboard layout) are collapsed under a "More" row.

### Install

```bash
adb install -r org.omarchyremote-1.1.35.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.48 or newer.
