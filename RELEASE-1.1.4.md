## The phone keeps its own place

Pairing now sends the token this phone already holds, so the computer can tell a
returning device from one that merely guessed its id. The token is kept outside
the pairing record that is cleared, so when the computer stops — or the app is
reinstalled over itself — scanning the QR again lands on the same device entry
instead of adding a second copy of the phone with its own file queue, clipboard
and notifications. The saved token is only sent to the same computer address (host and port);
the connection it travels on is still pinned to the new QR's certificate.

This goes with the plugin's device-bound pairing and mirror sessions: a phone can
no longer take over another phone's id, watch another phone's mirror, reply to
another phone's notification, or read the merged notification deck.

### Install

```bash
adb install -r org.omarchyremote-1.1.4.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Update the plugin with it (1.4.5): the two halves agree on the pairing proof and
on the device-tagged notification actions.
