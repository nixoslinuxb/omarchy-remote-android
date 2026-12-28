## Clearer action refusals and reply errors

- Bar action refusals (for example a permission the computer has not granted)
  appear as a notice on the page rather than being dropped.
- Replies that arrive with HTTP 200 but carry an error object are surfaced as
  errors, not treated as success.

### Install

```bash
adb install -r org.omarchyremote-1.1.34.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.45 or newer.
