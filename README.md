# Omarchy Remote (Android)

A media remote for a computer running [Omarchy](https://omarchy.org) with the
`yhcramo.remote` bar plugin. Scan the QR code shown on the computer and the
phone becomes a remote for whatever is playing there.

Android 16 (API 36) only, written in Kotlin with Jetpack Compose.

## Features

- Play / pause, next, previous, seek ±10 seconds
- Volume up / down / mute and a volume slider
- Album art, title, artist, album, live playback state
- QR pairing with a camera scanner and a manual-link fallback
- Certificate pinning: the app trusts exactly the certificate whose SHA-256
  fingerprint came from the QR code

## Pairing and trust

The pairing payload is:

```
https://<computer-ip>:8765/#t=<token>&f=<sha256-fingerprint>
```

- The token sits in the URL fragment, which is never sent to the server, so it
  cannot be observed on the network.
- The computer generates a new certificate and a new token on every start, so
  restarting it requires scanning a new QR code.
- The app rejects any certificate whose fingerprint does not match; a wrong pin
  fails during the TLS handshake, before a single request is sent.
- The token is stored in a private `SharedPreferences` file and excluded from
  backup and device transfer.

## Requirements

- Computer and phone on the same Wi-Fi network
- `omarchy-remote` service running on the computer (started from the bar icon)
- Android 16 / API 36

## Build

The project needs JDK 21 and an Android SDK with platform 36.

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=$HOME/sdk
./gradlew :app:assembleDebug     # installable debug APK
./gradlew :app:assembleRelease   # minified release APK
```

Outputs:

```
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/apk/release/app-release.apk
```

Release signing reads `keystore.properties` from the project root:

```properties
storeFile=keystore/omarchy-remote.jks
storePassword=...
keyAlias=omarchy-remote
keyPassword=...
```

Without that file the release build is produced unsigned. Both the keystore and
its properties are git-ignored.

## Install

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Layout

| File | Role |
|---|---|
| `MainActivity.kt` | Activity, camera permission, routes between pair and remote |
| `PairScreen.kt` | QR scanner screen, manual link entry |
| `QrScanner.kt` | CameraX preview + ZXing decoding |
| `RemoteClient.kt` | QR parsing, pinned TLS, HTTP calls, pairing storage |
| `RemoteViewModel.kt` | Polling state, commands, album art loading |
| `RemoteScreen.kt` | The remote UI |
| `Theme.kt` | Omarchy colour palette |

## Limits

- Media control only; no remote keyboard or mouse yet.
- One computer at a time. Unpair to switch.
- The app polls once per second; it is not a push connection.
