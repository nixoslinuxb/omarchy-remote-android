## Share with the other phone

When more than one phone is connected, **Send clipboard** and **Send files**
now ask which device the share is for: the computer itself, or another
connected phone. The computer relays the share — a clipboard lands on the
target phone's clipboard, a file waits in its outbox and arrives in
`Downloads/OmarchyRemote/` with the usual notification. With a single phone
nothing changed: the tap goes straight to the computer.

### Pairing proof

The computer no longer hands an existing device's token to anyone holding the
pairing key. Pairing sends the token this phone already holds, so the computer
can tell a returning device from one that guessed its id. The token is kept
outside the pairing record that is cleared, so when the computer stops and the
phone drops back to the QR screen, scanning again lands on the same device
entry instead of adding a duplicate. Upgraded installs backfill that store as
soon as they load their pairing, and the proof is tied to the computer's host
and port — the certificate rotates on every start, but the connection the
proof travels on is still pinned to the new QR's certificate.

### Install

```bash
adb install -r org.omarchyremote-1.1.5.apk
```

Android 16 (API 36). Signed with the project release key.

### Computer side

Needs plugin 1.4.8 (`/api/clipboard` and `/api/upload` accept a target phone).
