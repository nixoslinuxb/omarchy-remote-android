## Live video asks the desktop first

- Opening the media page no longer starts capturing the computer's screen on
  its own: the phone sends a request, the computer's user is asked in the bar
  (allow / deny), and the phone shows **"Waiting for approval"** until they
  answer. Each phone is approved separately.
- If the request is denied or the computer stops the stream (for example
  because the approved window is no longer the one visible), the media page
  returns to the artwork instead of asking again in a loop.

### Install

```bash
adb install -r org.omarchyremote-1.1.13.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.21.
