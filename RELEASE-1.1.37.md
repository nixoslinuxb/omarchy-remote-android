## Ring vibration permission and lint fixes

- **Ring vibration fixed**: the manifest declared `USE_VIBRATE` (not an
  Android permission) instead of `VIBRATE`, so the vibrate call was rejected
  and "find my phone" only rang silently. The correct `VIBRATE` permission is
  now declared; the phone rings and vibrates.
- **Lint clean**: camera permission is checked explicitly before opening the
  camera (the open calls are annotated with the reason), and a
  `android.hardware.telephony` `required="false"` feature was added so
  `READ_SMS` does not make Play assume the app needs telephony hardware.
  `./gradlew :app:lintDebug` reports 0 errors.

### Install

```bash
adb install -r org.omarchyremote-1.1.37.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.51 or newer.
