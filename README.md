# Omarchy Remote (Android)

A media remote for a computer running [Omarchy](https://omarchy.org) with the
`yhcramo.remote` bar plugin. Scan the QR code shown on the computer and the
phone becomes a remote for whatever is playing there.

Android 16 (API 36) only, written in Kotlin with Jetpack Compose.

**Türkçe:** [README.tr.md](README.tr.md)

## Tests

```bash
./gradlew :app:testDebugUnitTest
```

The JVM unit tests cover the request-failure mapping (a TLS failure during a
service restart must not be treated as a changed certificate and clear the
pairing), the permission gates for older computers, and the bar page helpers
(ring volume math, weather glyphs, formatting). GitHub Actions runs the tests
and builds a debug APK on every push (`.github/workflows/ci.yml`).

## Permissions and confirmations

What a phone may do that can run commands or change the computer is a
capability granted **on the computer** (`omarchy-remote perms <phone> allow
terminal`); the phone shows the computer's answer in the terminal page and in
notices when an action is refused. Unpairing, starting a system update and
forgetting a Bluetooth device ask for confirmation on the phone first.

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="19%" alt="Trackpad page" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="19%" alt="Shortcuts from the Omarchy keybindings" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="19%" alt="Browser chords" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="19%" alt="Terminal page" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width="19%" alt="Trackpad with the phone keyboard open" />
</p>

Trackpad, the Omarchy keybinding list, browser chords, the terminal page, and the
trackpad with the phone keyboard open.

## Bar widgets on the phone

The **Bar** button on the remote page (the grid icon) opens the widgets that
sit on the computer's Omarchy bar as native phone pages: a glass list with one
SVG icon, the widget's name and a live summary per row, and an animated page
for each widget when tapped:

- **Weather** — location, animated condition glyph, temperature, feels like,
  humidity, wind, next 24 hours and a 7-day range chart (Open-Meteo through
  the computer).
- **System** — animated rings for CPU / GPU / RAM / disk, temperatures and
  host details (uptime, cores), refreshed every two seconds.
- **World clocks** — every city of the bar's World clocks widget with live
  seconds, day/night glyph and the offset from the phone's time.
- **Clock** — a large clock with a seconds ring and tick marks.
- **Workspaces** — the workspaces as numbered tabs (1, 2, 3, 4 …) at the top
  (tap a number to switch the computer to it), and
  the open applications as icon tiles below. Hold an app tile and drop it on
  a workspace number to move that window to that workspace.
- **Audio** — volume ring, slider, mute and step buttons for the default
  output, with the output's name.
- **Network** — wired/wireless summary with IP, download/upload rates and ping
  to the gateway, saved wired and wireless connections (tap to activate),
  connected devices, Wi-Fi radio switch and nearby Wi-Fi networks (tap to join;
  secured ones ask for the password).
- **Bluetooth** — radio on/off and paired devices with connect/disconnect.
- **Audio** — one big ring is the volume control (drag around the arc); the
  icon inside the ring mutes / unmutes; output devices below switch the
  default sink.
- **Workspaces** — also previous / next workspace buttons.
- **Updates** — start `omarchy-update` in a terminal on the computer, or check
  again.
- **Monitors** — brightness slider, scale chips, refresh-rate chips and one
  desktop text-size slider (shell, GTK apps and terminals).
- **Agents** — AI agent usage from Omarchy: ready agents, today's prompts and
  tokens, rate-limit bars with reset times, top models and a 7-day activity
  strip.
- **Power** — battery and power-profile chips (Power saver / Balanced /
  Performance).
- **Monitors** — also rotation chips (0° / 90° / 180° / 270°).
- **Bluetooth** — also scans for nearby devices and pairs new ones.
- **Weather** — °C / °F switch and a location field (city name saved to the
  computer's Weather widget).
- **Audio** — also lists input devices (microphones) to pick the default
  source.
- **System** — also shows the top processes by CPU.
- **Apps (omarchy.menu)** — the computer's applications as an icon-only grid
  (each application's own icon, with a search field); tap an icon to open it
  on the computer.
- **Indicators, Tray, Shure MV7+** — read-only pages for the bar's status
  indicators, tray items and microphone panel.
- **Power, Keyboard layout** — power profile / battery, active keyboard
  layout.

Pages poll only their own data while open; the list refreshes while visible.
The data comes from the computer's plugin (`GET /api/bar`, `GET /api/bar/<id>`,
`POST /api/bar/<id>/action`), so the plugin must be 1.4.38 or newer.

## Mirror fixes (1.1.39)

- The phone re-reports its accessibility/control state whenever the computer's
  view differs, so control survives service restarts.
- Mirror source changes are driven from the polling loop, so switching between
  screen and camera works while the app is in the background.
- Camera mirror uses the encoder's input surface (created before `start()`);
  the YUV fallback picks a concrete colour format and feeds the matching layout.
- Screen capture is capped at 1600 px on the long edge so the encoder keeps the
  requested frame rate.

## Camera orientation and source switching (1.1.40)

The camera header carries the sensor orientation (rotation) and mirror flag so
the computer shows the camera picture upright. The mirror window is sized from
the active source, so switching Camera -> Screen keeps the phone's portrait
shape instead of a large square window.

## OBS Studio page (1.1.43)

The OBS icon in the remote header opens a native OBS Studio page backed by the
computer's `obs-websocket` v5 connection. It shows live/recording badges with
elapsed time and paused state, start/stop stream and recording (stopping asks
for confirmation first; the plugin refuses an unconfirmed stop), pause
recording, virtual camera, replay buffer save/start, studio mode with
program/preview scenes and transition trigger, scene switching (long-press
selects the preview scene in studio mode), source visibility in the current
program scene (the eye toggles visibility) and a picker button, audio mute and
volume sliders, scene transition and
duration, and OBS FPS/CPU/skipped-frame stats. The picker button opens OBS's
portal source chooser **on the phone**: a native liquid-glass panel lists the
computer's screens, open windows and workspaces from `/api/obs` (`picker`), and
tapping one sends `picker_choose` so the chosen screen or window becomes the
capture source. **Region on computer** hands that one request to the computer's
GTK picker (the portal's region selector cannot run on the phone); if no phone
answers, the computer picker opens automatically. While OBS restarts its capture,
a **Preparing the source picker…** loading card covers the page instead of
flashing "OBS is not reachable". The page polls `/api/obs` while open and
sends actions to `/api/obs/action`; the plugin needs `omarchy-remote obs on`
and the per-phone `obs_control` permission (off by default). While a game is
running, the second screen header shows a LIVE/REC chip with elapsed time that
opens the same page. Icons are SVG assets (live, record, stop, eye, eye-off)
and the controls use the same liquid-glass material as the rest of the app.

## Mirror fast input, camera flip, adaptive quality (1.1.42)

- **Fast input**: `MirrorFastInput` connects to the optional virtual HID helper
  (`tools/uhid/UhidServer.java`, built to `tools/uhid/omarchy-uhid.dex`) on
  127.0.0.1 with a one-time token and forwards relative mouse motion, buttons,
  wheel and HID keys. Accessibility remains the fallback.
- **Camera flip**: the camera mirror listens on the input stream and switches
  between the back and front camera, rebuilding the encoder so the header
  carries the new rotation/mirror flags.
- **Adaptive quality** (`MirrorQualityLadder`, unit tested): three queue
  overflows inside 10 s step fps/bitrate down by a third and restart the
  encoder/upload; 30 s of calm steps back up to the requested ceiling.
- **Codec choice**: `auto`/`hevc`/`h264`/`av1` requested by the computer.

## Mirror recovery (1.1.41)

A bounded frame queue never blocks the encoder; when it waits for a keyframe and
the hardware encoder ignores the sync-frame request, the encoder is rebuilt after
2.5 s so the picture resumes. Every upload start discards stale frames and asks
for an IDR.

## Mirror latency

The phone-side mirror uses a bounded `MirrorFrameQueue` that never blocks the
encoder; overflow drops the backlog and resumes from a requested keyframe.
Hardware encoders advertising `FEATURE_LowLatency` are preferred and given
operating-rate/latency hints, and the viewer's keyframe requests are honoured
on stream start and after decoder errors. The mirror window shows an fps and
input-to-picture latency HUD.

## Design

- **App icon**: Omarchy's own square mark, taken from the installed asset
  `/usr/share/icons/hicolor/256x256/apps/omarchy.png`, traced to a vector and
  recoloured to Omarchy green (`#9ECE6A`) on the `#101315` adaptive-icon
  background. Legacy PNG mipmaps are generated from the same asset.
- **Splash**: the system splash and the in-app splash both show that same mark
  (`assets/omarchy-mark.svg`), so the first thing you see is Omarchy.
- **Liquid glass**: a blurred colour backdrop under translucent, hairline-bordered
  glass surfaces. No flat grey cards.
- **Icon-only controls**: every tappable control is a single modern SVG glyph in
  a glass capsule. There are no text buttons anywhere.
- **SVG assets**: `assets/icons/*.svg`, decoded with Coil and tinted at draw time.

## Features

- Play / pause, next, previous, and a **seek slider** with elapsed / total time
- **Dynamic island** pill with artwork, title and play/pause; tap it to expand
  previous/next controls
- **Seek bar** appears whenever the player can seek (some players only publish a
  duration while paused); releasing the thumb asks for that exact second and the
  thumb holds there until the player reports it has arrived
- Lock-screen and notification-shade media controls (MediaSession), including a
  **seek bar**: the session advertises `ACTION_SEEK_TO`, so dragging the
  system scrubber seeks the computer's player
- **Swipe on the artwork**: hold, then drag right for the previous track, left
  for the next one
- Volume slider; tap the volume icons to step, **long-press either one to mute**
- **Player picker**: when several players or browser tabs publish media, choose
  which one the remote drives
- **Screen mirror**: when the computer's mirror window opens, the phone asks for
  the system's screen-capture consent once and streams its own screen over the
  paired connection; the computer shows it and can tap, long-press, swipe,
  double-tap and type on it, with right click as Back and middle click as Home.
  Arrows, Home/End, Page Up/Down, Tab, forward Delete and Ctrl+C/X/V/A act on
  the focused field; outside a field the arrow keys scroll. **Screen off**
  (Ctrl+O in the window) turns the phone's display panel dark while mirroring
  keeps running on the computer. While a mirror is open the clipboard syncs
  both ways (clips marked sensitive are skipped). No USB cable, adb or scrcpy
  is involved. Control needs the included accessibility service, which the app
  offers to enable; without it the mirror is view-only. Stopping from the
  phone's notification closes the window.
- **Messaging notifications**: forwarded from the phone, with a reply action and
  a mark-as-read action. The forwarded card carries `canReply`/`canRead`, so the
  computer only offers the actions the notification actually supports (a
  calendar reminder offers neither). WhatsApp/Telegram expose their text directly; apps that
  render a custom layout (LineageOS Messaging) are read from the SMS inbox with
  `READ_SMS`, and "Mark read" fires the app's own mark-as-read action.
- **Trackpad page**: the mouse icon opens a pad where dragging moves the
  computer's pointer exactly, with left / middle / right click buttons.
  **Scroll**: keep one finger down on the pad and drag a second finger up or
  down.
- **Keyboard on the trackpad page**: the keyboard icon in the top-right opens
  the phone keyboard and types into the computer's focused window; tap it again
  to close. Backspace and Return are sent as real keys.
- **Shortcuts page**: the ⌘ icon on the trackpad page lists every Omarchy
  keybinding with a search box; tapping a row runs that chord on the computer.
  The globe icon in the top right switches to common in-app chords
  (Ctrl+W, Ctrl+Tab, Ctrl+Shift+Tab, Ctrl+L, …) that are sent as real key
  presses to the focused window.
- **Terminal page**: the terminal icon shows the line you are typing and sends
  it with Enter; the computer opens a terminal window and runs it, so sudo asks
  for its password there.
- The system back gesture (or the ‹ arrow) returns to the previous screen.
- The app keeps the pairing across app restarts, screen locks, and temporary
  network loss. It only returns to the QR screen when the computer really
  stopped the service (refused connection, confirmed by the `/health` probe), when
  the computer restarted (certificate changed), or when you unpair by hand.
- QR-only pairing; there is no manual link entry. The code carries a one-time
  key, and the app trades it for a token of its own — so several phones can be
  paired to one computer, each with its own clipboard, files and messages.
- **Game second screen**: when a fullscreen game starts on the computer
  (Steam, Epic/Heroic or a native fullscreen game), the phone switches by
  itself to a second screen: live **FPS**, **CPU / GPU / RAM / disk** usage and
  temperatures as liquid-glass cards with original SVG icons, and the
  computer's volume slider (volume icons mute on long-press). Leaving the game
  returns to the remote page; the close icon dismisses the dashboard until the
  game ends. FPS needs rusthud on the computer (installed with the plugin's companion setup; see the plugin README).
- **Live video while playing**: with the media page open and something
  playing, the cover area switches to the **live video of the player's window**
  on the computer. The computer captures the window with `gpu-screen-recorder`,
  remuxes it to H.264 + AAC, and the phone decodes it straight onto a
  SurfaceView (hardware H.264 decoder, AudioTrack for the sound). Nothing is
  captured until the computer's user allows the request: the media page shows
  "Waiting for approval" until they tap Allow in the computer's bar (or run
  `omarchy-remote live-allow`), and a denial returns to the artwork. When the
  approved window goes fullscreen on the computer the capture restarts at the
  new size and the phone video continues; if the window is hidden or covered
  the stream pauses ("Live view paused") and resumes when it is visible again. A
  fullscreen icon in the bottom-right corner of the live picture opens the
  video full screen in landscape, with a liquid-glass control overlay that
  fades out on itself while playing and returns on a tap (exit, title, seek
  bar, previous / play-pause / next, volume). Several
  phones can watch at once — each gets the same live stream in parallel. Sound
  plays on the phone only while headphones (wired, Bluetooth or USB) are
  connected: without headphones the phone stays silent, and unplugging them
  stops the audio immediately. Leaving the media page or backgrounding the app
  ends the stream; if the player window is not visible on the computer the page
  keeps showing the artwork.
- Album art, title, artist, album, live playback state
- **Browse phone files from the computer**: when the computer opens a phone's
  files (its Phone Files window or the mounted `~/Phones/<phone>` folder),
  Android's **all files access** grant is needed; the app shows a **Share
  phone files** card whose button opens the system screen to allow it (and a
  notification says so when the computer asks before it is granted). The
  computer then lists the phone's shared storage, copies files or whole folders
  to itself, and can copy files and folders from the computer into the folder
  it is viewing (and create, rename or delete items there). Copies land via a
  hidden temporary file moved into place; only the paired computer can use
  these routes. Access is only over the paired TLS connection and can be turned
  off at any time from Android settings.
- **Lock and presentation**: the **present** button opens a page to lock the
  computer, start presentation mode, advance slides (previous / next), blank
  the computer's screen or show a laser pointer that follows the mouse.
- **Notifications from the computer**: recent desktop notifications appear
  under **COMPUTER** on the remote page, newest first, each with a dismiss
  button. Incoming calls are forwarded to the computer with the phone's own
  Answer / Decline buttons, so a call can be handled from the bar.
- **Instant game clips**: the second screen shows a clip button while a game is
  running; it saves the last 30 seconds to the computer's `~/Videos/Game Clips`
  (needs `gpu-screen-recorder` on the computer). The result appears as a glass
  notice at the bottom of the second screen ("Clip saved: Replay_….mp4") and
  the button stays disabled with a saving icon while the clip is written, so an
  accidental double tap cannot save a six-second leftover. The FPS card graphs
  the last ~90 seconds.
- **Resumable transfers**: a file sent from the computer resumes after a
  dropped connection from the byte it reached instead of starting over, and
  retries automatically with a "paused — retrying" notification showing the
  progress.
- **Screenshots**: the screenshot button on the remote page (and on the game
  second screen next to the clip button) asks the computer to capture its
  screen. The picture is saved there in `~/Pictures/Screenshots/` and arrives
  on the phone in `Downloads/OmarchyRemote/` with a "File received"
  notification; the phone shows "Screenshot saved: …".
- **Send clipboard**: one tap copies the phone clipboard onto the computer. When
  another phone is connected, a small sheet first asks which device it should go
  to: the computer, or one of the other connected phones. Sent to another phone
  it is an offer the recipient has to accept.
- **Receive clipboard**: when the bar's paste icon is pressed, the next poll puts
  the computer's clipboard on this phone (with a short notice). A clipboard
  shared by another phone appears as a card naming the sender with accept and
  decline buttons; the text only lands on this phone's clipboard when accepted.
- **Receive files from another phone**: files another phone shares arrive in
  `Downloads/OmarchyRemote/` with the same received notification. Phone-to-phone
  transfers are capped (1 GiB per file, 2 GiB / 200 files queued per phone)
- **Send folders**: the folder button opens the system folder picker; a folder
  can be added several times before sending, so multiple folders go in one
  batch. The folder tree is kept on the computer (`~/Documents/omarchy-remote/
  <folder>/...`) and on another phone (`Downloads/OmarchyRemote/<folder>/...`).
  Received folder files from the computer keep the same structure.
- **Direct phone-to-phone (P2P)**: when another phone shows the bolt on its row
  in the send sheet, clipboard, files and folders go straight to that phone over
  a pinned TLS listener on the phone itself instead of through the computer.
  The computer only introduces the two phones; if the direct path fails the
  share falls back to the computer relay. Clipboard shares still wait for the
  receiver's accept card.
- **Battery and Find phone**: the phone reports its battery so the computer's
  bar can show it, and rings / vibrates for up to a minute when the computer
  (bar bell button or `omarchy-remote ring`) asks to find it, with a Stop action
  in the notification.
- **Folder structure when receiving from the computer**: files queued from a
  folder on the computer arrive under their folder path in
  `Downloads/OmarchyRemote/`
- **Send files or photos**: pick one or several at once; each lands in
  `~/Documents/omarchy-remote/`, sent one after another with a "Sent n of m"
  counter. With another phone connected, the same device sheet asks whether the
  files are for the computer or for one of the other phones; relayed files wait
  in that phone's outbox and arrive in its `Downloads/OmarchyRemote/`
- **Receive files**: files queued on the computer with **Send to phone** are
  downloaded and saved to `Downloads/OmarchyRemote/` on the phone. A real
  Android notification reports **File received** (or **File not received** with
  the reason), so the result is visible when the app is in the background or the
  screen is off.
- Large transfers stream in both directions; there is no size limit
- QR pairing with a camera scanner (there is no manual link entry)
- Certificate pinning: the app trusts exactly the certificate whose SHA-256
  fingerprint came from the QR code

## Notifications

The app uses Android's `NotificationListenerService`, so it can forward messaging
notifications and reply through the notification's own RemoteInput action. No SMS
or messaging permission is needed. Grant notification access once on first run.

The computer can silence this forwarding from the bar (the bell icon).

## Licensing

Every dependency is open source, and every one is Apache-2.0 apart from the BSD
parts of CameraX:

| Component | License |
|---|---|
| Kotlin, kotlinx, Compose (JetBrains) | Apache-2.0 |
| AndroidX (activity, lifecycle, core, compose) | Apache-2.0 |
| CameraX | Apache-2.0 + BSD |
| OkHttp, Okio | Apache-2.0 |
| Coil 3 (image/SVG loading) | Apache-2.0 |
| Androidsvg (via Coil) | Apache-2.0 |
| ZXing core | Apache-2.0 |
| Guava / AutoValue annotations (transitive) | Apache-2.0 |
| jspecify (transitive) | Apache-2.0 |
| HiddenApiBypass (LSPosed) | Apache-2.0 |

No proprietary or closed-source package is used. Icons are original SVGs
authored for this project, so no third-party icon licence applies.


## Pairing and trust

The pairing payload is:

```
https://<computer-ip>:8765/#t=<token>&f=<sha256-fingerprint>
```

- The token sits in the URL fragment, which is never sent to the server.
- The computer generates a new certificate and a new token on every start, so
  restarting it requires scanning a new QR code.
- The app rejects any certificate whose fingerprint does not match; a wrong pin
  fails during the TLS handshake, before a single request is sent.
- The token is stored in a private `SharedPreferences` file and excluded from
  backup and device transfer.

## Requirements

- Computer and phone on the same Wi-Fi network
- `omarchy-remote` running on the computer (started from the bar icon)
- Android 16 / API 36

## Build

Needs JDK 21 and an Android SDK with platform 36.

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=$HOME/sdk
./gradlew :app:assembleDebug     # installable debug APK
./gradlew :app:assembleRelease   # minified release APK
```

Outputs:

```
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/apk/release/app-release.apk            # signed
app/build/outputs/apk/release/app-release-unsigned.apk   # unsigned
```

Release signing reads `keystore.properties` from the project root:

```properties
storeFile=keystore/omarchy-remote.jks
storePassword=...
keyAlias=omarchy-remote
keyPassword=...
```

Both the keystore and its properties are git-ignored.

Without that file a plain `assembleRelease` produces an unsigned APK, which is
what distributors build: F-Droid and other repositories compile from source and
sign with their own key. For a local release install, ask for signing explicitly
so a missing keystore fails instead of leaving you with an uninstallable APK:

```bash
./gradlew :app:assembleRelease -Pomarchy.requireSigning
```

## Install

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Toolchain

| Component | Version |
|---|---|
| Gradle | 9.2.0 |
| Android Gradle Plugin | 8.13.0 |
| Kotlin | 2.4.21 |
| Compose BOM | 2025.10.01 |
| Coil (SVG) | 3.5.0 |
| OkHttp | 5.2.1 |
| CameraX | 1.5.1 |
| ZXing core | 3.5.3 |

No deprecated libraries are used: Compose Material icons were removed in favour
of the SVG assets, and no API marked deprecated is called by app code. The only
remaining deprecation notes during a build come from the Android Gradle Plugin
declaring its own dependencies with multi-string notation, which is a future
Gradle 10 concern for the plugin, not this app.

## Layout

| File | Role |
|---|---|
| `MainActivity.kt` | Activity, camera permission, routes between pair and remote |
| `PairScreen.kt` | Glass pairing screen, QR scanner layer, manual link entry |
| `QrScanner.kt` | CameraX preview + ZXing decoding |
| `RemoteClient.kt` | QR parsing, pinned TLS, HTTP calls, pairing storage |
| `RemoteViewModel.kt` | Polling state, commands, album art loading |
| `RemoteScreen.kt` | The glass remote UI, icon-only transport |
| `Glass.kt` | `AssetIcon`, `GlassIconButton`, glass panel modifier |
| `LiquidBackdrop.kt` | Blurred colour fields behind the glass |
| `Theme.kt` | Omarchy colour palette |
| `OmarchyRemoteApp.kt` | Coil image loader with the SVG decoder |

## Limits

- One computer at a time. Unpair to switch.
- The app polls once per second; it is not a push connection.
- The phone must run Android 16 (API 36); older versions are not supported.

## Signing safety

The release key never lives in this repository. `keystore.properties` is
recreated from a password manager for a release build and deleted afterwards.

To keep it that way, enable the bundled hook once per clone:

```bash
git config core.hooksPath githooks
```

It refuses to commit `keystore.properties`, `*.jks`, `*.keystore`, `*.p12`,
`*.pfx`, private keys, and any file that stages a literal `storePassword=` or
`keyPassword=` value.
