## Per-phone permissions, confirmations and a pairing fix

- **Per-phone permissions**: the computer now tracks what each paired phone may
  do (`terminal`, `system update`, Bluetooth forget are off by default, app
  launching is on). The app honours them: a refused action is shown as a
  notice that names the missing permission instead of failing silently.
- **Confirmations**: unpairing, starting a system update and forgetting a
  Bluetooth device ask for confirmation on the phone first.
- **Bluetooth**: a Forget button was added for paired devices.
- **Pairing fix**: only a pinned-certificate fingerprint mismatch (or HTTP 401)
  expires the pairing; other TLS or network errors remain retryable.
- **Tests**: JVM unit tests and a CI workflow were added.

### Install

```bash
adb install -r org.omarchyremote-1.1.33.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.45 or newer.
